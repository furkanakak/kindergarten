"use client";

import { useInfiniteQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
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
import { Field, Input } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { BarButton, PageHeader } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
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
      <PageHeader
        title="Fotoğraf ve video"
        color={moduleColor("gal")}
        extra={children.length > 1 ? <ChildTabs items={children} value={child?.id} onChange={setChildId} /> : undefined}
      />
      {child && !child.mediaConsent && (
        <div className="card tint row" style={{ gap: 10, padding: 12, flexWrap: "nowrap" }}>
          <Icon name="lock" size={28} />
          <small className="flex-1">
            {child.firstName} için fotoğraf ve video izni verilmemiş; öğretmenler onu etiketleyemez. İzni “Gizlilik ve onaylar” ekranından verebilirsiniz.
          </small>
        </div>
      )}
      {child && <MediaFeed filter={{ participantId: child.id }} />}
    </>
  );
}

function StaffGallery() {
  const { viewer } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [uploading, setUploading] = useState(false);
  const canUpload = can(viewer, "POST /api/media/uploads");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canUpload);
  return (
    <>
      <PageHeader
        title="Fotoğraf ve video"
        color={moduleColor("gal")}
        actions={canUpload && group && <BarButton icon="plus" label="Yeni paylaşım" onClick={() => setUploading(true)} />}
        extra={<GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />}
      />
      {group && <MediaFeed filter={{ groupId: group.id }} />}
      {canUpload && group && (
        <Sheet open={uploading} onClose={() => setUploading(false)} title="Yeni paylaşım">
          <UploadForm groupId={group.id} />
        </Sheet>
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
    <>
      <MediaGrid items={items} />
      {feed.hasNextPage && (
        <Button variant="secondary" fill busy={feed.isFetchingNextPage} onClick={() => feed.fetchNextPage()}>
          Daha fazla göster
        </Button>
      )}
    </>
  );
}

/** Prototipteki "Yeni gönderi": dosya alanı, açıklama, etiketlenecek çocuk çipleri ve izin uyarısı. */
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
  const noConsent = participants.data?.filter((p) => !p.mediaConsent) ?? [];

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (file && !fileProblem && tagged.size > 0) upload.mutate(file);
  };

  return (
    <form key={formKey} onSubmit={submit} className="grid gap-3.5">
      <label className="drop" style={{ cursor: "pointer" }}>
        <Icon name="cam" size={44} />
        <b>{file ? file.name : "Fotoğraf ya da video"}</b>
        <small className="muted">Dokunun ve dosya seçin</small>
        <input
          type="file"
          className="sr-only"
          accept={rules ? acceptAttribute(rules) : "image/*,video/*"}
          required
          aria-invalid={fileProblem ? true : undefined}
          onChange={(e) => setFile(e.target.files?.[0] ?? null)}
        />
      </label>
      {fileProblem && (
        <p role="alert" className="note" style={{ color: "var(--danger)", fontWeight: 700 }}>
          {fileProblem}
        </p>
      )}
      <Field label="Açıklama">
        {(id) => <Input id={id} value={caption} onChange={(e) => setCaption(e.target.value)} maxLength={rules?.captionMaxLength ?? 200} />}
      </Field>
      <fieldset className="grid gap-2">
        <legend className="lbl mb-2">Fotoğraftaki çocuklar</legend>
        <p className="note">En az bir çocuk seçin. Paylaşımı yalnızca etiketlenen çocukların velileri görür ve bildirim alır.</p>
        {participants.isPending && <Loading />}
        {participants.isError && <ErrorNotice error={participants.error} />}
        {participants.data && (
          <div className="flex flex-wrap gap-2">
            {participants.data.map((p) => (
              <button
                key={p.id}
                type="button"
                className={`chip${tagged.has(p.id) ? " on" : ""}`}
                aria-pressed={tagged.has(p.id)}
                disabled={!p.mediaConsent}
                style={p.mediaConsent ? undefined : { opacity: 0.5 }}
                onClick={() => toggle(p.id)}
              >
                {fullName(p)}
              </button>
            ))}
          </div>
        )}
        {noConsent.length > 0 && (
          <div className="card tint row" style={{ gap: 10, padding: 12, flexWrap: "nowrap" }}>
            <Icon name="lock" size={28} />
            <small className="flex-1">
              <b>{noConsent.map((p) => p.firstName).join(", ")}</b> için fotoğraf izni yok; etiketlenemez.
            </small>
          </div>
        )}
      </fieldset>
      {upload.isError && <ErrorNotice error={upload.error} />}
      {upload.isSuccess && <SuccessNotice>Paylaşıldı.</SuccessNotice>}
      {upload.isPending && (
        <div className="grid gap-1">
          <div className="prog" role="presentation">
            <i style={{ width: `${Math.round(progress * 100)}%` }} />
          </div>
          <small className="muted">%{Math.round(progress * 100)} yüklendi</small>
        </div>
      )}
      <Button type="submit" fill icon="check" busy={upload.isPending} disabled={!file || fileProblem !== null || tagged.size === 0}>
        Paylaş
      </Button>
    </form>
  );
}
