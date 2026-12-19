/**
 * Icon, Avatar, Badge and PatientCell: the smallest T-Medical building blocks.
 * Markup and class names match the design so tmedical.css styles them.
 *
 * Author: Adedara Samuel
 */
import { cx } from "@/lib/tm/cx";
import type { ReactNode } from "react";

import { initials } from "@/lib/tm/format";

import { ICONS, type IconName } from "./icons";

export type { IconName };

export function Icon({ name, className = "" }: { name: IconName; className?: string }) {
  return (
    <svg
      className={cx("icon", className)}
      viewBox="0 0 24 24"
      aria-hidden="true"
      // Static, trusted markup from the icon set above.
      dangerouslySetInnerHTML={{ __html: ICONS[name] }}
    />
  );
}

export function Avatar({
  person,
  className = "",
}: {
  person?: { name?: string; photo?: string; logo?: string } | null;
  className?: string;
}) {
  const src = person?.photo || person?.logo;
  return (
    <span className={cx("avatar", className)}>
      {/* eslint-disable-next-line @next/next/no-img-element -- data: URIs and uploads, not optimisable */}
      {src ? <img src={src} alt="" /> : initials(person?.name)}
    </span>
  );
}

/** Status -> badge colour. Unknown statuses render as a neutral badge. */
export const TONES: Record<string, string> = {
  Active: "success",
  "Pending payment": "warning",
  Pending: "warning",
  Suspended: "danger",
  Invited: "info",
  Disabled: "",
  "Awaiting payment": "warning",
  Waiting: "info",
  "In progress": "violet",
  Completed: "success",
  Processing: "info",
  "Awaiting doctor": "violet",
  "Partially Fulfilled": "warning",
  Cancelled: "",
  "Fully Paid": "success",
  "Partially Paid": "warning",
  Unpaid: "danger",
  Failed: "danger",
  Refunded: "info",
  "In stock": "success",
  "Low stock": "warning",
  "Out of stock": "danger",
  "Expiring soon": "warning",
  Expired: "danger",
  Successful: "success",
  Requested: "warning",
  Approved: "success",
  Rejected: "danger",
  Done: "success",
  Normal: "success",
  High: "danger",
  Low: "warning",
  Abnormal: "danger",
};

export function Badge({
  status,
  tone,
  children,
}: {
  status: string;
  tone?: string;
  children?: ReactNode;
}) {
  const t = tone ?? TONES[status];
  return <span className={cx("badge", t && `badge--${t}`)}>{children ?? status}</span>;
}

/** Photo, bold name and "ID · extra" line, used in every patient/staff table. */
export function PatientCell({
  person,
  sub,
}: {
  person: { id: string; name: string; photo?: string };
  sub?: ReactNode;
}) {
  return (
    <div className="member-cell">
      <Avatar person={person} className="avatar--sm" />
      <div className="member-cell__text">
        <b>{person.name}</b>
        <div className="member-cell__meta">
          {person.id}
          {sub ? <> · {sub}</> : null}
        </div>
      </div>
    </div>
  );
}

/** Lock card shown when the role lacks access to a screen. */
export function EmptyState({
  icon,
  title,
  children,
  action,
}: {
  icon?: IconName;
  title: string;
  children?: ReactNode;
  action?: ReactNode;
}) {
  return (
    <div className="empty-state">
      {icon ? (
        <span className="chip-icon">
          <Icon name={icon} className="icon--lg" />
        </span>
      ) : null}
      <h2>{title}</h2>
      {children ? <p>{children}</p> : null}
      {action}
    </div>
  );
}
