// an http(s) address, with or without the scheme: a host name or IPv4 address, then an optional
// port, path, query and fragment. Written so a string can only match one way, which keeps the
// check fast on long inputs that almost match:
// - a host name label is bounded to the DNS limit of 63 characters, so its inner hyphen run
//   can't overlap the repeated label group without limit
// - the path has to start with "/". Before, it could start with any path character, including
//   letters and ".", so the end of the host and the start of the path could be split anywhere
const URL_PATTERN = new RegExp(
  String.raw`^(https?:\/\/)?` +
    String.raw`(([a-z\d](?:[a-z\d-]{0,61}[a-z\d])?\.)+[a-z]{2,}|` +
    String.raw`((\d{1,3}\.){3}\d{1,3}))` +
    String.raw`(\:\d+)?` +
    String.raw`(\/[\/\-a-z\d%_.~+]*)?` +
    String.raw`(\?[;&a-z\d%_.~+=-]*)?` +
    String.raw`(\#[-a-z\d_]*)?$`,
  "i"
);

export function isUrl(value) {
  return typeof value === "string" && URL_PATTERN.test(value);
}
