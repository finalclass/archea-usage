import { stableDenoPath } from "../rog/deno-path.ts";
function assert(value: unknown): asserts value {
  if (!value) throw new Error("Assertion failed");
}
const mise = "/home/u/.local/share/mise/installs/deno";
Deno.test("Installers write mise's version-independent Deno link", () => {
  const seen: string[] = [];
  const path = stableDenoPath(`${mise}/2.9.8/bin/deno`, (p) => {
    seen.push(p);
    return true;
  });
  assert(path === `${mise}/latest/bin/deno`);
  assert(seen.length === 1 && seen[0] === path);
  for (const keep of [`${mise}/latest/bin/deno`, "/usr/bin/deno"]) {
    assert(stableDenoPath(keep, () => false) === keep);
  }
});
Deno.test("Installers refuse a versioned Deno without a stable link", () => {
  let failed = false;
  try {
    stableDenoPath(`${mise}/2.9.8/bin/deno`, () => false);
  } catch {
    failed = true;
  }
  assert(failed);
});
