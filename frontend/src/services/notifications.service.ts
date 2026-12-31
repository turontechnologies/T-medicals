/**
 * Notifications (contract §14). The server creates them; the app lists them and marks them read.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type { NotificationFilters, NotificationPage } from "@/types/api-models";

import { clean } from "./platform.service";

type Unread = { unread: number };

export const notificationsService = {
  list: (f: NotificationFilters = {}) =>
    api.get<NotificationPage>(endpoints.notifications.list, { params: clean(f) }),
  unreadCount: () => api.get<Unread>(endpoints.notifications.unreadCount),
  read: (id: string) => api.post<Unread>(endpoints.notifications.read(id)),
  readAll: () => api.post<Unread>(endpoints.notifications.readAll),
};
