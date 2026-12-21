#!/usr/bin/env python3
"""Index reviewed native/browser still pairs without capturing or resampling."""

from collections import defaultdict
from pathlib import Path
import subprocess
import sys


REFS = Path("/tmp/opencode/refs")
RUN = Path("/tmp/opencode/pi-run")
NATIVE = RUN / "evidence"
OUTPUT = RUN / "comparison"
THEMES = ("light", "dark", "oled")
TREE = "5588/build29/branches"

# Explicit state allowlists, not a filename join. Other captures are inventory only.
THEMED = """
    sessions live live-options live-host-details live-message-actions live-run-details review
    display-feedback live-tool-output live-tool-patch review-adjacent-file
    review-line-selected context context-part-expanded context-session-totals
    context-busy skills skills-commands skills-skill-details skills-templates
    skills-template-details skills-extensions skills-shell-guard skills-test-status
    gestures voice-images voice-images-voice-ready composer composer-expanded
    composer-collapsed composer-paths
""".split()
ACTIONS = """
    sessions-archived sessions-search sessions-search-empty sessions-row-menu
    sessions-pinned sessions-projects-picker sessions-resumed
    live-model-picker live-model-selected composer-slash composer-slash-empty
    permission-dismiss permission-allow live-all-tools skills-test-widget
    review-file-list review-line-comment composer-template composer-image-pending composer-queued composer-recalled
    composer-image-recall composer-discarded
""".split()
GESTURES = """
    live-copy-message live-quote-message live-reuse-message gestures-edge-back gestures-sheet-dismiss
    review-all-expanded
""".split()
EXTRA = {
    "feedback": """sessions-archive-undo live-stopped context-compact-confirm
        context-compact-progress context-compact-cancel context-compacted""",
    "nested": """skills-skill-inserted skills-template-inserted skills-model-command review-removed-line-comment
        composer-add-menu composer-steer-pending""",
    "paths": "composer-path-inserted",
    "offline": "offline-host-details offline-draft offline-reconnecting offline-reconnected context-offline-guard",
    "media": """voice-images-voice-cancel voice-images-voice-retry voice-images-voice-edit
        voice-images-attached voice-images-removed voice-images-preview voice-images-image-sent""",
    "revoke": "pair-entry pair-confirm pair-cancel",
    "pair": "pair-paired pair-host-details",
    "denial": "permission-deny",
}
NOTES = {
    "live-host-details": "Same connected host sheet; mock-only host actions differ.",
    "pair-entry": "Android opens a real scanner; camera text and action differ.",
    "pair-confirm": "Used loopback QR. The matching number was checked and redacted before saving.",
    "pair-paired": "One PC; the browser adds a second PC and a sample session.",
    "pair-host-details": "The paired PC is studio-mac. The browser switches to its second PC.",
    "voice-images-picker": "Android owns the initial photo picker, including its colors and layout.",
    "voice-images-picker-selected": "The same two images. Android describes the upload destination above the grid.",
    "steer-queue-file-attached": "V2 replaces the @ trigger with a plain path.",
    "display-feedback": "Android omits controls for the browser presentation and design notes.",
    "sessions-projects-picker": "Only the selected project is available.",
    "offline-reconnected": "The edited suffix remains in the native draft.",
    "offline-reconnecting": "The edited suffix remains in the native draft.",
    "voice-images-preview": "Generic title for a local photo.",
    "voice-images": "Listening in both; transcript progress is time-dependent.",
    "live-copy-message": "Android confirmed the copy. Chromium fell back to manual selection.",
    "skills-shell-guard": "The Android sheet lists the actual companion policy.",
    "tree-continue-reply": "Both composers are focused and empty.",
}
MOTION = {
    "v1/offline": "5586/offline-retry",
    "v1/permission": "5586/permission",
    "v1/steer-queue": "5588/build30/delivery/steer-queue",
    "v1/sessions": "5588/build30/delivery/sessions-search",
    "v1/pair": "5586/cosmetic/pair",
    "v1/live-tools": "5586/live-model",
    "v1/review": "5586/cosmetic/review",
    "v2/voice-images": "5586/voice",
    "v2/context": "5586/context-compaction",
    "v2/tree": f"{TREE}/tree-navigation",
    "v2/sessions": "5586/sessions",
    **{f"v2/{clip}": f"5586/cosmetic/{clip}" for clip in
       ("live-tools", "gestures", "review", "skills", "composer")},
}


def png(path):
    return Path(path + ".png")


def pairs():
    for theme in THEMES:
        folder = "5586" if theme == "light" else f"5586/{theme}"
        dirs = {
            "native": f"5586/{theme}",
            "picker": f"5588/build31/picker/{theme}",
            "welcome": f"5588/cosmetic/welcome/{theme}",
            "paths": f"5588/cosmetic/paths/{theme}",
            "feedback": f"5588/build33/feedback/{theme}",
            "branches": TREE if theme == "light" else f"5588/build31/branches/{theme}",
            "nested": "5586/cosmetic" if theme == "light" else f"5588/build31/nested/{theme}",
        }
        if theme == "light":
            dirs.update(pair="5586/cosmetic", gestures="5586/cosmetic")
        if theme == "dark":
            dirs.update(pair="5588/build31/pair", revoke="5588/build33/revoke")
        scenes = {
            "native": THEMED, "actions": ACTIONS,
            "welcome": ["sessions-new-empty", "live-fork-message"],
            "gestures": GESTURES + ["gestures-edge-cancelled"],
            "picker": ["voice-images-picker", "voice-images-picker-selected"],
            "branches": """tree tree-prompt-preview tree-current-reply tree-reply-preview tree-fork-draft
                tree-draft-guard tree-continue-reply tree-continue-prompt tree-empty""".split(),
            **{script: names.split() for script, names in EXTRA.items()},
        }
        captures = {}
        for script, names in scenes.items():
            for scene in names:
                still = "gestures-edge-list" if scene == "gestures-edge-cancelled" else scene
                native = png(f"{dirs.get(script, folder)}/{still}")
                captures[scene] = native, script
                yield png(f"v2/{theme}/{scene}"), native, f"qa/{script}.py"
        if theme == "oled":
            continue
        for scene, script in (("permissions", "actions"), ("offline", "offline")):
            yield png(f"v1/{theme}/{scene}"), png(f"{folder}/{scene}"), f"qa/{script}.py"
        # Where V2 refined a V1 control, use the same native action for both references.
        aliases = {
            "pair": "pair-entry", "steer-queue": "composer", "steer-queue-queued": "composer-queued",
            "steer-queue-recalled": "composer-recalled", "steer-queue-steer-pending": "composer-steer-pending",
            "steer-queue-add-context": "composer-add-menu", "steer-queue-file-attached": "composer-path-inserted",
        }
        shared = """live sessions review live-tool-output live-tool-patch live-options live-host-details
            live-model-picker live-model-selected live-stopped sessions-search sessions-search-empty
            sessions-projects-picker sessions-resumed sessions-new-empty review-file-list review-line-selected
            review-line-comment review-all-expanded review-removed-line-comment permission-allow permission-dismiss
            permission-deny offline-draft offline-host-details offline-reconnected offline-reconnecting
            pair-paired pair-host-details pair-confirm pair-cancel""".split()
        for scene in [*shared, *aliases]:
            native, script = captures[aliases.get(scene, scene)]
            yield png(f"v1/{theme}/{scene}"), native, f"qa/{script}.py (V2 controls)"


def inventory_section(title, paths):
    groups = defaultdict(list)
    for path in sorted(paths):
        groups[path.parent].append(f"`{path.stem}`")
    return [f"\n## {title}\n", *(
        f"- `{directory}`: {', '.join(names)}" for directory, names in groups.items()
    ), *(["- None."] if not groups else [])]


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    rows, missing = [], []
    compared_refs, compared_native = set(), set()
    failed = False
    for ref, native, source in sorted(pairs()):
        if not (REFS / ref).is_file() or not (NATIVE / native).is_file():
            missing.append(f"- `{ref}` ↔ `{native}`: expected file missing.")
            continue
        dest = Path("stills") / ref.with_suffix("")
        result = subprocess.run(
            [sys.executable, Path(__file__).with_name("compare.py"),
             REFS / ref, NATIVE / native, OUTPUT / dest],
            capture_output=True, text=True,
        )
        if result.returncode:
            failed = True
            print(result.stderr, file=sys.stderr, end="")
            missing.append(f"- `{ref}` ↔ `{native}`: compare.py rejected the pair.")
            continue
        compared_refs.add(ref)
        compared_native.add(native)
        links = " · ".join(f"[{label}]({dest}/{filename})" for label, filename in (
            ("Side by side", "side-by-side.png"), ("Overlay", "overlay.png"),
            ("Diff", "diff.png"), ("Report", "report.txt"),
        ))
        note = NOTES.get(ref.stem, "")
        rows.append(f"| `{ref}` | `{native}` ({source}) | {links} | {note} |")

    refs = {p.relative_to(REFS) for p in REFS.glob("v[12]/*/*.png")}
    natives = {p.relative_to(NATIVE) for p in NATIVE.glob("558[68]/**/*.png")
               if not p.name.endswith("-raw.png") and "compare" not in p.parts}
    clips = []
    for source, capture in MOTION.items():
        version, name = source.split("/")
        ref = REFS / version / "motion" / f"{name}.mp4"
        native = NATIVE / f"{capture}.mp4"
        if not ref.is_file() or not native.is_file():
            missing.append(f"- `{source}` ↔ `{capture}`: expected motion clip missing.")
        else:
            clips.append(f"| [{source}](../../refs/{version}/motion/{name}.mp4) | [{capture}](../evidence/{capture}.mp4) |")
    lines = [
        "# Native still comparisons",
        "",
        f"{len(rows)} pairs from {len(compared_refs)} browser and {len(compared_native)} native stills. "
        f"Reference paths are relative to `{REFS}`; native paths to `{NATIVE}`.",
        "Pairs match the named UI state, not necessarily scroll, elapsed times, fixture details,"
        " or platform rendering. These stills do not establish visual parity or interaction passes.",
        "",
        "The browser crop is 412 × 884. Native inputs are the existing 412 × 884 previews downsampled"
        " by the capture tooling from 824 × 1768, not 1:1 native rasters."
        " `compare.py` did not crop, resize or mask these inputs; status/nav and keyboard pixels"
        " count, as do any resulting app layout shifts. Compare the controls relative to the keyboard edge.",
        "",
        "| Browser reference (left) | Native still (right) | Artifacts | State notes |",
        "| --- | --- | --- | --- |",
        *rows,
        "\n## Related motion recordings\n",
        "Normal speed. These show related actions with different pauses, touch paths and keyboard timings."
        " Review transitions at the input event, not by absolute clip time."
        " The native pairing clip begins after confirmation to keep camera and QR data private.\n",
        "| Browser | Emulator |",
        "| --- | --- |",
        *clips,
        "\n## Not compared\n",
        "- Camera frames and credentials are not exported. The expired confirmation number was redacted.",
        "- Selection uses Android’s photo picker; the native picker and browser gallery differ.",
        "- API 37 uses the matched tree fixture here. Real RPC and other display profiles use different data.",
        "- Other stills below lack an approved counterpart or duplicate a selected capture."
        " Names only; not links. Comparator self-tests are outside the still inventory.",
        *missing,
        *inventory_section("Unpaired browser stills", refs - compared_refs),
        *inventory_section("Unpaired native stills", natives - compared_native),
        "",
    ]
    (OUTPUT / "INDEX.md").write_text("\n".join(lines), encoding="utf-8")
    print(f"{len(rows)} comparisons and index in {OUTPUT}")
    return int(failed or bool(missing) or not rows)


if __name__ == "__main__":
    sys.exit(main())
