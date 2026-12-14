"use client";

import { useInfiniteQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { ChildTabs, GroupSelect, useSelectedChild, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { useGroupParticipants } from "@/features/children/queries";
import { can, isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { useMeta } from "@/lib/api/meta";
import { fullName } from "@/lib/format";
import { uploadMedia } from "@/lib/media/upload";
import { acceptAttribute, uploadProblem } from "@/lib/media/upload-rules";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, Loading, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Input } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { MediaGrid } from "./media-grid";

const PAGE_SIZE = 24;

export function Gallery() {
  const { viewer } = useSession();
  return isGuardian(viewer) ? <GuardianGallery /> : <StaffGallery />;
}

/** Veli yalnızca çocuğunun etiketli olduğu fotoğraf ve videoları görür (sunucu kuralı). */
function GuardianGallery() {
  const { children, child, setChildId } = useSelectedChild();
  return (
    <>
      <PageHeader title="Fotoğraf ve video" />
      <ChildTabs items={children} value={child?.id} onChange={setChildId} />
      {child && !child.mediaConsent && (
        <p className="mb-4 rounded-lg bg-amber-50 p-3 text-sm text-amber-900">
          {child.firstName} için fotoğraf ve video izni verilmemiş; öğretmenler onu etiketleyemez. İzni “Gizlilik ve onaylar” ekranından verebilirsiniz.
        </p>
      )}
      {child && <MediaFeed filter={{ participantId: child.id }} />}
    </>
  );
}

function StaffGallery() {
  const { viewer } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  return (
    <>
      <PageHeader title="Fotoğraf ve video" actions={<GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />} />
      {group && (
        <div className="space-y-6">
          {can(viewer, "POST /api/media/uploads") && <UploadForm groupId={group.id} />}
          <MediaFeed filter={{ groupId: group.id }} />
        </div>
      )}
    </>
  );
}

function MediaFeed({ filter }: { filter: { groupId?: string; participantId?: string } }) {
  const feed = useInfiniteQuery({
    queryKey: ["media", filter],
    initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam }) => unwrap(api.GET("/api/media", { params: { query: { ...filter, cursor: pageParam, limit: PAGE_SIZE } } })),
    getNextPageParam: (page) => page.nextCursor ?? undefined,
  });

  if (feed.isPending) return <Loading />;
  if (feed.isError) return <ErrorNotice error={feed.error} onRetry={() => feed.refetch()} />;
  const items = feed.data.pages.flatMap((p) => p.items);
  if (items.length === 0) return <Empty>Henüz paylaşılmış fotoğraf ya da video yok.</Empty>;
  return (
    <div className="space-y-4">
      <MediaGrid items={items} />
      {feed.hasNextPage && (
        <div className="text-center">
          <Button variant="secondary" busy={feed.isFetchingNextPage} onClick={() => feed.fetchNextPage()}>
            Daha fazla göster
          </Button>
        </div>
      )}
    </div>
  );
}

function UploadForm({ groupId }: { groupId: string }) {
  const queryClient = useQueryClient();
  const participants = useGroupParticipants(groupId);
  const [file, setFile] = useState<File | null>(null);
  const [caption, setCaption] = useState("");
  const [tagged, setTagged] = useState<Set<string>>(new Set());
  const [progress, setProgress] = useState(0);
  const [formKey, setFormKey] = useState(0);

  const upload = useMutation({
    mutationFn: (selected: File) => uploadMedia({ file: selected, groupId, caption, participantIds: [...tagged] }, setProgress),
    onSuccess: () => {
      setFile(null);
      setCaption("");
      setTagged(new Set());
      setProgress(0);
      setFormKey((k) => k + 1);
      void queryClient.invalidateQueries({ queryKey: ["media"] });
    },
  });

  const toggle = (id: string) =>
    setTagged((current) => {
      const next = new Set(current);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const rules = useMeta().data?.upload;
  const fileProblem = file && rules ? uploadProblem(file, rules) : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (file && !fileProblem && tagged.size > 0) upload.mutate(file);
  };

  return (
    <Card title="Yeni paylaşım">
      <form key={formKey} onSubmit={submit} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Fotoğraf ya da video" hint={fileProblem && <span role="alert" className="text-red-700">{fileProblem}</span>}>
            {(id) => (
              <Input
                id={id}
                type="file"
                accept={rules ? acceptAttribute(rules) : "image/*,video/*"}
                required
                aria-invalid={fileProblem ? true : undefined}
                onChange={(e) => setFile(e.target.files?.[0] ?? null)}
              />
            )}
          </Field>
          <Field label="Açıklama">
            {(id) => <Input id={id} value={caption} onChange={(e) => setCaption(e.target.value)} maxLength={rules?.captionMaxLength ?? 200} />}
          </Field>
        </div>
        <fieldset>
          <legend className="mb-2 text-sm font-medium text-stone-700">Fotoğraftaki çocuklar</legend>
          <p className="mb-2 text-xs text-stone-500">En az bir çocuk seçin. Paylaşımı yalnızca etiketlenen çocukların velileri görür ve bildirim alır.</p>
          {participants.isPending && <Loading />}
          {participants.isError && <ErrorNotice error={participants.error} />}
          {participants.data && (
            <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
              {participants.data.map((p) => (
                <div key={p.id} className="flex items-center gap-2">
                  <Checkbox label={fullName(p)} checked={tagged.has(p.id)} disabled={!p.mediaConsent} onChange={() => toggle(p.id)} />
                  {!p.mediaConsent && <Badge tone="warning">fotoğraf izni yok</Badge>}
                </div>
              ))}
            </div>
          )}
        </fieldset>
        {upload.isError && <ErrorNotice error={upload.error} />}
        {upload.isSuccess && <SuccessNotice>Paylaşıldı.</SuccessNotice>}
        <div className="flex items-center gap-3">
          <Button type="submit" busy={upload.isPending} disabled={!file || fileProblem !== null || tagged.size === 0}>
            Paylaş
          </Button>
          {upload.isPending && <span className="text-sm text-stone-600">%{Math.round(progress * 100)} yüklendi</span>}
        </div>
      </form>
    </Card>
  );
}
