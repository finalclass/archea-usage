// Systemd units must survive Deno upgrades. mise removes the exact version
// directory an installer ran from, so prefer its version-independent `latest`
// link and refuse to write a unit that would break on the next upgrade.
export function stableDenoPath(
  execPath: string,
  exists: (path: string) => boolean,
): string {
  const mise = execPath.match(/^(.*\/installs\/deno\/)([^/]+)(\/bin\/deno)$/);
  if (!mise) return execPath;
  if (!/\d/.test(mise[2])) return execPath;
  const latest = `${mise[1]}latest${mise[3]}`;
  if (exists(latest)) return latest;
  throw new Error(
    `Deno ${execPath} is a versioned mise install without a "latest" link; ` +
      "run the installer with a version-independent Deno",
  );
}

export function installedDeno(): string {
  return stableDenoPath(Deno.execPath(), (path) => {
    try {
      return Deno.statSync(path).isFile;
    } catch {
      return false;
    }
  });
}
