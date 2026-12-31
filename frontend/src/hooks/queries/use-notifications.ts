/**
 * Notifications (contract §14). The bell polls the cheap unread count every minute and on
 * focus; the list is fetched only when the dropdown or the page is open.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useInfiniteQuery, useQuery } from "@tanstack/react-query";

import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import { notificationsService } from "@/services/notifications.service";
import type { NotificationFilters } from "@/types/api-models";

export function useUnreadCount(enabled = true) {
  return useQuery({
    queryKey: queryKeys.notifications.unread(),
    queryFn: () => notificationsService.unreadCount(),
    enabled,
    refetchInterval: 60_000,
    refetchOnWindowFocus: true,
  });
}

export function useNotifications(f: NotificationFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.notifications.list(f),
    queryFn: () => notificationsService.list(f),
    enabled,
    placeholderData: keepPreviousData,
    refetchInterval: enabled ? 60_000 : false,
  });
}

/** The Notifications page: 20 at a time, "Show more" fetches the next page (§14.1). */
export function useNotificationPages(f: Omit<NotificationFilters, "page" | "size">) {
  return useInfiniteQuery({
    queryKey: queryKeys.notifications.list({ ...f, pages: true }),
    queryFn: ({ pageParam }) => notificationsService.list({ ...f, page: pageParam, size: 20 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.last ? undefined : last.page + 1),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}

/** Keeps the bell in step with the count the server returns, then refreshes the lists. */
function settle(r: { unread: number }) {
  const qc = getQueryClient();
  qc.setQueryData(queryKeys.notifications.unread(), r);
  void qc.invalidateQueries({ queryKey: ["notifications", "list"] });
}

/** Marks one read. Quiet on failure: it is a side effect of opening the link. */
export async function markRead(id: string) {
  try {
    settle(await notificationsService.read(id));
  } catch {
    /* the next poll corrects the dot */
  }
}

export async function markAllRead() {
  settle(await notificationsService.readAll());
}
