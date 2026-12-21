#!/usr/bin/env python3
"""Plan/resume and publish official releases, and keep the "next release" draft notes.

Merges into main no longer publish anything (owner decision 2026-12-08,
docs/specs/2026-12-08-release-when-we-decide.md). An official release is a hand run of the
Release app workflow on main: it ships everything merged since the last release. Mutations run
only in the serialized main workflows.
"""

import argparse
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time


OWNER = "hoangkien1703"
GRADLE = "app/build.gradle.kts"
VERSION = re.compile(r"(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")
MARKER = re.compile(r"<!-- automatic-release-v1 (\{[^\n]+\}) -->")
# The one draft release that lists what is merged but not released yet. It is never published.
NEXT_MARKER = "<!-- next-release-v1 -->"
NEXT_TAG = "next-release"
SKIP_LABEL = "release:skip"
# Every job in .github/workflows/android.yml is in one of these sets; a test keeps them in sync with the workflow.
REQUIRED_JOBS = {"changes", "verify-build", "managed-device-tests"}
# Jobs introduced after v1.9.60 that always run when present (never skippable), kept separate from
# REQUIRED_JOBS so PRs merged before the workflow split still pass release verification.
SUB_JOBS = {"checks-and-tests"}
# Jobs skipped when a PR changes no file the Android build or device tests depend on. verify-build
# and managed-device-tests (required) pass only when every non-skipped job passed or that skip was
# decided (docs/specs/2026-12-08-faster-pr-checks.md, docs/specs/2026-12-09-faster-ci-pipeline.md).
SKIPPABLE_JOBS = {"lint", "build-preview-release", "build-play-bundle", "device-tests"}
# A release that fixes a security problem (owner decision 2026-10-30): apps older than it are
# told at once, and this stays true after later ordinary releases. Separate from release:* labels.
SECURITY_LABEL = "security:critical"
APK_NAME = "DualSub-Replay.apk"
# Right under the download link in a security release's notes; the app's Security update dialog links to this page.
SECURITY_NOTE = ("🔒 **This release fixes a security problem.** Please update. "
                 "Older versions show a Security update message until they do.\n\n")
# The site's own copy of the newest APK: the GitHub app's in-app browser can hang at 100% on GitHub's link.
APK_BACKUP_URL = "https://hoangkien1703.github.io/dual-sub-replay/DualSub-Replay.apk"
UPDATE_INFO_NAME = "update-info.json"
# A PR's "Thanks: @login, @login" line names the people outside the project whose idea, bug
# report or testing it ships (owner decision 2026-11-21); its release notes thank them by name.
THANKS = re.compile(r"^[ \t]*Thanks:[ \t]*([^\r\n]*)$", re.MULTILINE)
GITHUB_LOGIN = re.compile(r"(?<![\w@/.-])@([A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38})(?![\w-])")
MAX_THANKED = 20
READ_RETRY_SECONDS = 5


def command(*args, input_text=None):
    try:
        return subprocess.run(args, input=input_text, text=True, check=True, capture_output=True).stdout
    except subprocess.CalledProcessError as error:
        # The log showed only the exit status, never why (next-notes, 2026-12-10): print what the command said.
        if error.stderr:
            print(error.stderr.strip(), file=sys.stderr)
        raise


class GitHub:
    def __init__(self, repository):
        self.repository = repository

    def api(self, path, data=None, method=None):
        args = ["gh", "api", f"repos/{self.repository}/{path}"]
        if data is not None:
            args += ["--method", method or "POST", "--input", "-"]
            return json.loads(command(*args, input_text=json.dumps(data)))
        # A read changes nothing, so a passing GitHub error gets one more try (a read of a merged PR
        # failed once and passed a minute later, next-notes 2026-12-10). Writes are never repeated.
        try:
            return json.loads(command(*args))
        except subprocess.CalledProcessError:
            time.sleep(READ_RETRY_SECONDS)
            return json.loads(command(*args))

    def delete(self, path):
        command("gh", "api", "--method", "DELETE", f"repos/{self.repository}/{path}")

    def pages(self, path, key=None):
        result = []
        for page in range(1, 1001):
            separator = "&" if "?" in path else "?"
            response = self.api(f"{path}{separator}per_page=100&page={page}")
            items = response[key] if key else response
            result.extend(items)
            if len(items) < 100:
                return result
        raise ValueError("Pagination limit exceeded; refusing incomplete release history")


def version_tuple(value):
    if not VERSION.fullmatch(value):
        raise ValueError(f"Invalid stable version: {value!r}; expected X.Y.Z")
    return tuple(map(int, value.split(".")))


def stable_tag(tag):
    return tag.startswith("v") and VERSION.fullmatch(tag[1:]) is not None


def release_request(value):
    """The version asked for when a release is started: patch (default), minor, major or exact X.Y.Z."""
    value = (value or "").strip() or "patch"
    if value not in ("patch", "minor", "major"):
        version_tuple(value)
    return value


def labels(pr):
    return {label["name"] for label in pr.get("labels", [])}


def app_change(pr):
    """Whether a merged PR can change the APK: every PR except release:skip ones (AGENTS.md)."""
    return SKIP_LABEL not in labels(pr)


def thanks_note(prs):
    """The release notes' thank-you line for the PRs' `Thanks:` logins, or "" when they have none."""
    if isinstance(prs, dict):
        prs = [prs]
    body = "\n".join(re.sub(r"<!--[\s\S]*?-->", "", pr.get("body") or "") for pr in prs)
    logins = {}
    for line in THANKS.findall(body):
        for login in GITHUB_LOGIN.findall(line):
            if login.lower() != OWNER:
                logins.setdefault(login.lower(), login)
    names = ["@" + login for login in list(logins.values())[:MAX_THANKED]]
    if not names:
        return ""
    joined = names[0] if len(names) == 1 else ", ".join(names[:-1]) + " and " + names[-1]
    return f"🙏 Thanks to {joined} for helping shape this release.\n\n"


def download_note(repository, version):
    """The release notes' first lines: a big link that downloads this release's APK (owner request 2026-12-22)."""
    url = f"https://github.com/{repository}/releases/download/v{version}/DualSub-Replay.apk"
    return (f"# [⬇️ Download DualSub Replay v{version} for Android]({url})\n\n"
            "Open the downloaded file to install or update the app. "
            f"Download stuck? [Try this link instead]({APK_BACKUP_URL}) (always the newest version).\n\n")


def security_fix(pr):
    return SECURITY_LABEL in labels(pr)


def minimum_safe_version_code(releases, meta):
    """The highest version code of a published security release, or of [meta] when it is one; 0 when none."""
    codes = [metadata(item)["version_code"] for item in releases
             if not item["draft"] and metadata(item) and metadata(item).get("security")]
    if meta.get("security"):
        codes.append(meta["version_code"])
    return max(codes, default=0)


def update_info(version, code, minimum_safe, apk, patches=None):
    """What the app reads from the latest release to learn about it (`update-info.json`).

    [patches] are `tools/apk_patch.py release` entries: small downloads that turn an earlier
    release's APK into this one (owner pick 2026-11-08). Older apps ignore them.
    """
    data = Path(apk).read_bytes()
    info = {"schema": 1, "version": version, "version_code": code,
            "minimum_safe_version_code": minimum_safe, "apk": APK_NAME,
            "sha256": hashlib.sha256(data).hexdigest(), "size": len(data)}
    if patches:
        info["patches"] = patches
    return info


def next_version(previous, request):
    major, minor, patch = version_tuple(previous)
    if request == "patch":
        result = (major, minor, patch + 1)
    elif request == "minor":
        result = (major, minor + 1, 0)
    elif request == "major":
        result = (major + 1, 0, 0)
    else:
        result = version_tuple(request)
    if result <= (major, minor, patch):
        raise ValueError("An explicit version must exceed every existing/reserved stable version")
    return ".".join(map(str, result))


def metadata(release):
    match = MARKER.search(release.get("body") or "")
    return json.loads(match[1]) if match else None


def gradle_version(source):
    name = re.search(r'^val appVersionName = "([^"]+)"$', source, re.MULTILINE)
    code = re.search(r"^val appVersionCode = ([0-9]+)$", source, re.MULTILINE)
    if not name or not code:
        raise ValueError("Cannot find appVersionName/appVersionCode in Gradle source")
    version_tuple(name[1])
    return name[1], int(code[1])


def historical_version_code(source):
    # Early releases declared versionCode directly inside defaultConfig.
    match = re.search(r"^\s*(?:val appVersionCode|versionCode) = ([0-9]+)\s*$", source, re.MULTILINE)
    if not match:
        raise ValueError("Cannot determine a historical Android versionCode")
    return int(match[1])


def versioned_source(source, version, code):
    gradle_version(source)
    if not 0 < code <= 2100000000:
        raise ValueError("Android versionCode is out of range")
    source = re.sub(r'^val appVersionName = "[^"]+"$', f'val appVersionName = "{version}"', source, flags=re.MULTILINE)
    return re.sub(r"^val appVersionCode = [0-9]+$", f"val appVersionCode = {code}", source, flags=re.MULTILINE)


def verify_ci(api, pr):
    runs = api.pages(
        f"actions/workflows/android.yml/runs?event=pull_request&head_sha={pr['head']['sha']}",
        "workflow_runs",
    )
    # Do not accept a successful run for an older commit, another PR, or an older retry.
    # GitHub can clear pull_requests after merge or branch deletion. The exact
    # final head SHA and workflow identity remain available in that case.
    runs = [run for run in runs if run["head_sha"] == pr["head"]["sha"]
            and (not run["pull_requests"]
                 or any(item["number"] == pr["number"] for item in run["pull_requests"]))]
    if not runs:
        raise ValueError("No Android PR CI run exists for the final PR head")
    run = max(runs, key=lambda item: item["id"])
    if run["status"] != "completed" or run["conclusion"] != "success":
        raise ValueError("The latest Android PR CI run must complete successfully before release")
    jobs = api.pages(f"actions/runs/{run['id']}/jobs?filter=latest", "jobs")
    successful = {job["name"] for job in jobs if job["conclusion"] == "success"}
    # A matrix job's name is "<job id> (<matrix values>)".
    allowed_skip = [job for job in jobs if job["conclusion"] == "skipped"
                    and job["name"].split(" (", 1)[0] in SKIPPABLE_JOBS]
    if not REQUIRED_JOBS <= successful or any(job["conclusion"] != "success" and job not in allowed_skip for job in jobs):
        raise ValueError("All required Android jobs must succeed; skipped/cancelled jobs do not qualify")
    return run["id"]


def stable_tags():
    return [tag for tag in command("git", "tag", "--list").splitlines() if stable_tag(tag)]


def latest_tag(tags):
    return max(tags, key=lambda tag: version_tuple(tag[1:]), default=None)


def unreleased(api, target, tags):
    """The PRs merged into main up to [target] since the latest release, oldest first, and any
    first-parent commits on main that did not come from a merged PR."""
    base = latest_tag(tags)
    shas = command("git", "rev-list", "--first-parent", "--reverse", target,
                   *([f"^{base}"] if base else [])).split()
    numbers, orphans = [], []
    for sha in shas:
        found = {pr["number"] for pr in api.pages(f"commits/{sha}/pulls")
                 if pr.get("merged_at") and pr["base"]["ref"] == "main"}
        if not found:
            orphans.append(sha)
        elif len(found) > 1:
            raise ValueError(f"Cannot tell which PR brought {sha} into main")
        elif next(iter(found)) not in numbers:
            numbers.append(next(iter(found)))
    return [api.api(f"pulls/{number}") for number in numbers], orphans


def highest_version(tags, releases, baseline):
    versions = [baseline] + [tag[1:] for tag in tags]
    versions += [item["tag_name"][1:] for item in releases if stable_tag(item["tag_name"])]
    return max(versions, key=version_tuple)


def prepare(api, target, request, actor):
    """Reserve (or resume) the official release of main at [target]: every PR merged since the last release."""
    if actor != OWNER:
        raise ValueError(f"Only {OWNER} can start an official release (this run was started by {actor!r})")
    request = release_request(request)
    command("git", "fetch", "origin", "main")
    command("git", "merge-base", "--is-ancestor", target, "origin/main")
    releases = api.pages("releases")
    existing = [release for release in releases if metadata(release)
                and metadata(release)["merge_sha"] == target]
    if len(existing) > 1:
        raise ValueError("Multiple release reservations exist for this commit")
    if existing and not existing[0]["draft"]:
        return {"eligible": False, "reason": f"main at {target[:12]} is already {existing[0]['tag_name']}"}
    tags = stable_tags()
    if any(command("git", "rev-parse", f"{tag}^{{commit}}").strip() == target for tag in tags):
        return {"eligible": False, "reason": "Already released by the previous/manual workflow"}
    previous = latest_tag(tags)
    prs, orphans = unreleased(api, target, tags)
    if orphans:
        raise ValueError("main has commits that no merged PR brought in; refusing to release them: "
                         + ", ".join(sha[:12] for sha in orphans))
    if not existing and not prs:
        raise ValueError(f"Nothing was merged into main since {previous}; there is nothing to release")
    if not existing and not any(app_change(pr) for pr in prs):
        raise ValueError(f"Every PR merged since {previous} is {SKIP_LABEL}: the app has not changed")
    ci_runs = {}
    for pr in prs:
        if pr["base"]["repo"]["full_name"] != api.repository or not pr.get("merged") \
                or (pr.get("merged_by") or {}).get("login") != OWNER:
            raise ValueError(f"PR #{pr['number']} was not merged into main by {OWNER}; refusing to release it")
        try:
            ci_runs[str(pr["number"])] = verify_ci(api, pr)
        except ValueError as error:
            raise ValueError(f"PR #{pr['number']}: {error}") from None
    if existing:
        release = existing[0]
        meta = metadata(release)
        if release["tag_name"] != "v" + meta["version"] or release["target_commitish"] != meta["release_sha"]:
            raise ValueError("The reserved draft has been edited; refusing to change its identity")
        return dict(meta, eligible=True, release_needed=True, release_id=release["id"], source_sha=meta["release_sha"],
                    minimum_safe_version_code=minimum_safe_version_code(releases, meta))

    # Never give a newer version to older app source than an earlier release or reservation.
    prior_sources = tags + [metadata(item)["merge_sha"] for item in releases if metadata(item)]
    for prior in prior_sources:
        if command("git", "merge-base", target, prior).strip() == target:
            raise ValueError("A newer commit already has a release version; refusing a source rollback")

    source = command("git", "show", f"{target}:{GRADLE}")
    baseline, base_code = gradle_version(source)
    codes = [base_code]
    for tag in tags:
        codes.append(historical_version_code(command("git", "show", f"{tag}:{GRADLE}")))
    for release in releases:
        meta = metadata(release)
        if stable_tag(release["tag_name"]) and meta:
            codes.append(meta["version_code"])
    version = next_version(highest_version(tags, releases, baseline), request)
    code = max(codes) + 1
    # A release-only commit keeps the tag reproducible without a bot push to main,
    # branch-protection bypass, or another CI/release loop. Only two constants change.
    parent = api.api(f"git/commits/{target}")
    tree = api.api("git/trees", {
        "base_tree": parent["tree"]["sha"],
        "tree": [{"path": GRADLE, "mode": "100644", "type": "blob",
                  "content": versioned_source(source, version, code)}],
    })
    numbers = [pr["number"] for pr in prs]
    commit = api.api("git/commits", {"message": f"Release v{version} from main ({len(numbers)} merged PRs)",
                                     "tree": tree["sha"], "parents": [target]})
    meta = {"prs": numbers, "merge_sha": target, "release_sha": commit["sha"],
            "version": version, "version_code": code, "ci_runs": ci_runs,
            "security": any(security_fix(pr) for pr in prs)}
    published = [release["tag_name"] for release in releases
                 if not release["draft"] and not release["prerelease"] and stable_tag(release["tag_name"])]
    notes_request = {"tag_name": "v" + version, "target_commitish": commit["sha"]}
    if published:
        notes_request["previous_tag_name"] = max(published, key=lambda tag: version_tuple(tag[1:]))
    notes = api.api("releases/generate-notes", notes_request)["body"]
    since = f" since {previous}" if previous else ""
    body = (download_note(api.repository, version) + (SECURITY_NOTE if meta["security"] else "")
            + "Preview builds install separately. The `.sha256` file under Assets verifies the download.\n\n"
            f"Built from `main` at `{target[:12]}`: {len(numbers)} merged PRs{since}.\n\n"
            + thanks_note(prs) + notes + "\n\n<!-- automatic-release-v1 " + json.dumps(meta, sort_keys=True) + " -->\n")
    # Persist before building. Drafts reserve both version numbers across failures.
    release = api.api("releases", {"tag_name": "v" + version, "target_commitish": commit["sha"],
                                   "name": f"DualSub Replay v{version}", "body": body,
                                   "draft": True, "prerelease": False})
    return dict(meta, eligible=True, release_needed=True, release_id=release["id"], source_sha=commit["sha"],
                minimum_safe_version_code=minimum_safe_version_code(releases, meta))


def next_notes_body(prs, orphans, previous, previous_date, today):
    app = [pr for pr in prs if app_change(pr)]
    other = [pr for pr in prs if not app_change(pr)]
    since = f"since {previous}" if previous else "so far"
    if previous_date:
        days = (today - previous_date).days
        since += f" (released {previous_date.isoformat()}, {days} day{'' if days == 1 else 's'} ago)"
    lines = [f"**Not published.** {len(app)} app change{'' if len(app) == 1 else 's'} and "
             f"{len(other)} other change{'' if len(other) == 1 else 's'} merged into `main` {since}. "
             "To release them, ask Claude, or run *Actions → Release app → Run workflow* on `main`.", ""]
    security = [pr for pr in prs if security_fix(pr)]
    if security:
        lines += ["🔒 Includes a security fix (" + ", ".join(f"#{pr['number']}" for pr in security)
                  + "): release it soon.", ""]
    if orphans:
        lines += ["⚠️ Commits on `main` that no merged PR brought in (a release refuses them): "
                  + ", ".join(f"`{sha[:12]}`" for sha in orphans), ""]
    thanks = thanks_note(prs).strip()
    if thanks:
        lines += [thanks, ""]
    for heading, group in (("App changes", app), ("Website, docs and tools (not in the app)", other)):
        if group:
            lines.append(f"### {heading}")
            lines += [f"- {pr['title']} (#{pr['number']})" for pr in group]
            lines.append("")
    return "\n".join(lines) + NEXT_MARKER + "\n"


def next_notes(api, target, today):
    """Create, update or remove the one draft release that lists what is merged but not released."""
    tags = stable_tags()
    previous = latest_tag(tags)
    prs, orphans = unreleased(api, target, tags)
    releases = api.pages("releases")
    drafts = [item for item in releases if item["draft"] and NEXT_MARKER in (item.get("body") or "")]
    if not prs and not orphans:
        for item in drafts:
            api.delete(f"releases/{item['id']}")
        return None
    previous_release = next((item for item in releases if item["tag_name"] == previous and not item["draft"]), None)
    previous_date = None
    if previous_release and previous_release.get("published_at"):
        previous_date = datetime.date.fromisoformat(previous_release["published_at"][:10])
    baseline, _ = gradle_version(command("git", "show", f"{target}:{GRADLE}"))
    version = next_version(highest_version(tags, releases, baseline), "patch")
    data = {"name": f"Next release v{version} (not published)", "body": next_notes_body(
                prs, orphans, previous, previous_date, today),
            "target_commitish": target, "draft": True, "prerelease": False}
    if drafts:
        result = api.api(f"releases/{drafts[0]['id']}", data, method="PATCH")
        for item in drafts[1:]:
            api.delete(f"releases/{item['id']}")
    else:
        result = api.api("releases", dict(data, tag_name=NEXT_TAG))
    return result


def publish(api, release_id):
    release = api.api(f"releases/{release_id}")
    meta = metadata(release)
    if not meta:
        raise ValueError("Release reservation metadata is missing")
    if not release["draft"]:
        return  # Publication already completed, including a lost API response.
    if release["tag_name"] != "v" + meta["version"] or release["target_commitish"] != meta["release_sha"]:
        raise ValueError("Release reservation identity changed")
    if command("git", "rev-parse", "HEAD").strip() != meta["release_sha"]:
        raise ValueError("The checked-out source does not match the reserved release")
    assets = api.pages(f"releases/{release_id}/assets")
    required = {APK_NAME, APK_NAME + ".sha256", UPDATE_INFO_NAME}
    if not required <= {asset["name"] for asset in assets if asset["size"] > 0}:
        raise ValueError("The verified APK, its checksum and update-info.json must be uploaded before publication")
    releases = api.pages("releases")
    newer = any(not item["draft"] and not item["prerelease"] and stable_tag(item["tag_name"])
                and version_tuple(item["tag_name"][1:]) > version_tuple(meta["version"]) for item in releases)
    api.api(f"releases/{release_id}", {"draft": False, "prerelease": False,
                                      "make_latest": "false" if newer else "true"}, method="PATCH")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["prepare", "publish", "update-info", "next-notes"])
    parser.add_argument("--release-id", type=int)
    parser.add_argument("--version")
    parser.add_argument("--version-code", type=int)
    parser.add_argument("--minimum-safe-version-code", type=int, default=0)
    parser.add_argument("--apk")
    parser.add_argument("--patches", help="JSON list from tools/apk_patch.py release")
    parser.add_argument("--output")
    args = parser.parse_args()
    if args.action == "update-info":
        version_tuple(args.version)
        patches = json.loads(Path(args.patches).read_text()) if args.patches else None
        info = update_info(args.version, args.version_code, args.minimum_safe_version_code, args.apk, patches)
        Path(args.output).write_text(json.dumps(info, sort_keys=True) + "\n")
        return
    if os.environ["GITHUB_REF"] != "refs/heads/main":
        raise ValueError("Release automation must run from main")
    api = GitHub(os.environ["GITHUB_REPOSITORY"])
    if args.action == "publish":
        if not args.release_id:
            raise ValueError("A reserved release ID is required")
        publish(api, args.release_id)
        return
    if args.action == "next-notes":
        target = command("git", "rev-parse", "HEAD").strip()
        result = next_notes(api, target, datetime.datetime.now(datetime.timezone.utc).date())
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
            summary.write(result["body"].replace(NEXT_MARKER, "") if result else "Nothing is waiting for a release.\n")
        return
    if os.environ.get("GITHUB_EVENT_NAME") != "workflow_dispatch":
        raise ValueError("An official release is started by hand (workflow_dispatch) only")
    result = prepare(api, os.environ["GITHUB_SHA"], os.environ.get("RELEASE_REQUEST", ""),
                     os.environ.get("GITHUB_TRIGGERING_ACTOR") or os.environ.get("GITHUB_ACTOR", ""))
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        for key, value in result.items():
            if isinstance(value, (list, dict)):
                continue
            output.write(f"{key}={str(value).lower() if isinstance(value, bool) else value}\n")
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        summary.write("### Release plan\n\n```json\n" + json.dumps(result, indent=2) + "\n```\n")


if __name__ == "__main__":
    main()
