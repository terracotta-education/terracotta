import { describe, expect, it } from "vitest";

import { isUrl } from "./is-url";

describe("isUrl", () => {
  it("accepts web addresses, with or without the scheme", () => {
    expect(isUrl("https://example.com")).toBe(true);
    expect(isUrl("http://example.com/survey")).toBe(true);
    expect(isUrl("example.com/survey/start.html")).toBe(true);
    expect(isUrl("https://iu.qualtrics.com/jfe/form/SV_abc123?id=1&x=y#top")).toBe(true);
    expect(isUrl("https://xn--bcher-kva.example/")).toBe(true);
    expect(isUrl("http://127.0.0.1:8080/activity")).toBe(true);
    expect(isUrl("HTTPS://EXAMPLE.COM/Path")).toBe(true);
  });

  it("rejects things that aren't web addresses", () => {
    expect(isUrl("")).toBe(false);
    expect(isUrl("not a url")).toBe(false);
    expect(isUrl("ftp://example.com")).toBe(false);
    expect(isUrl("https://example")).toBe(false);
    expect(isUrl("https://-example.com")).toBe(false);
    expect(isUrl("https://example.com/has space")).toBe(false);
    expect(isUrl(null)).toBe(false);
  });

  // the old pattern let the path start without "/", so "example.comfoo" counted as a host
  // followed by a path
  it("needs a / between the host and the path", () => {
    expect(isUrl("https://example.com.foo")).toBe(true);
    expect(isUrl("https://example.com~foo")).toBe(false);
    expect(isUrl("https://example.com%2e")).toBe(false);
  });

  it("answers quickly for a long string that almost matches", () => {
    const start = performance.now();

    expect(isUrl("https://" + "a.".repeat(30000) + "a!")).toBe(false);
    expect(isUrl("https://" + "a".repeat(30000) + ".com!")).toBe(false);
    expect(performance.now() - start).toBeLessThan(200);
  });
});
