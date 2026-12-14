import { useQuery } from "@tanstack/react-query";
import { api, unwrap } from "@/lib/api/client";

export function useGroupParticipants(groupId: string | undefined) {
  return useQuery({
    queryKey: ["participants", groupId],
    enabled: !!groupId,
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/participants", { params: { path: { groupId: groupId! } } })),
  });
}
