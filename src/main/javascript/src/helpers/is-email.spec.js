import { describe, expect, it } from "vitest";

import { isEmail } from "./is-email";

describe("isEmail", () => {
  it("accepts ordinary addresses", () => {
    expect(isEmail("instructor@iu.edu")).toBe(true);
    expect(isEmail("first.last+tag@mail.example.co.uk")).toBe(true);
  });

  it("rejects addresses without a dotted domain", () => {
    expect(isEmail("instructor@localhost")).toBe(false);
    expect(isEmail("instructor@iu.")).toBe(false);
    expect(isEmail("instructor@.iu.edu")).toBe(false);
    expect(isEmail("instructor@iu..edu")).toBe(false);
  });

  it("rejects spaces, a missing or second @, and anything that isn't text", () => {
    expect(isEmail("in structor@iu.edu")).toBe(false);
    expect(isEmail("instructor.iu.edu")).toBe(false);
    expect(isEmail("a@b@iu.edu")).toBe(false);
    expect(isEmail("")).toBe(false);
    expect(isEmail(null)).toBe(false);
    expect(isEmail(undefined)).toBe(false);
  });

  it("answers quickly for a long string that almost matches", () => {
    const start = performance.now();

    expect(isEmail("a@" + "b.".repeat(50000) + " ")).toBe(false);
    expect(performance.now() - start).toBeLessThan(200);
  });
});
