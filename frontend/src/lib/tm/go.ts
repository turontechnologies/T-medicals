/**
 * Navigate from code that is not a component (dialog callbacks, actions).
 * AppShell registers Next's router here; before that it falls back to a full load.
 *
 * Author: Adedara Samuel
 */
let push: (href: string) => void = (href) => window.location.assign(href);

export function setNavigator(fn: (href: string) => void) {
  push = fn;
}

export const go = (href: string) => push(href);
