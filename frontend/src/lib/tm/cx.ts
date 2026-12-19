/**
 * Join class names, skipping falsy values: cx("btn", active && "is-active").
 *
 * Use this for every conditional className. Do not build class strings with
 * leading spaces inside JSX (`${on ? " is-active" : ""}`): the Tailwind
 * Prettier plugin trims whitespace in className strings and would glue the
 * classes together.
 *
 * Author: Adedara Samuel
 */
export const cx = (...parts: (string | false | null | undefined | 0)[]) =>
  parts.filter(Boolean).join(" ");
