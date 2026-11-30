// something@domain.tld: no spaces, one "@", and a domain made of dot separated labels. Each
// label excludes "." itself, so the pattern can only split a string one way and can't backtrack
// (the old /^[^\s@]+@[^\s@]+\.[^\s@]+$/ let "." fall on either side of the domain's dot).
const EMAIL_PATTERN = /^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/;

export function isEmail(value) {
  return typeof value === "string" && EMAIL_PATTERN.test(value);
}
