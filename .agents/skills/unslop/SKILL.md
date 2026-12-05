---
name: unslop
description: Audit and polish existing UI by removing template-like clutter, clarifying hierarchy, and giving the product a recognizable visual focus. Use when the user asks to unslop, refine, or visually redesign an app screen, dashboard, or website. Covers native Android Jetpack Compose and web UI.
license: CC-BY-4.0
metadata:
  author: Damir Sokolovsky
  upstream: https://github.com/heydamir/unslop
  revision: 620163eedb3529d9cd23a3994ed8d287d06f760d
---

# Unslop

Adapted for Codex and native Android from [unslop](https://github.com/heydamir/unslop) by Damir Sokolovsky ([@heydamir](https://x.com/heydamir)), licensed under [CC BY 4.0](LICENSE). Keep the attribution in copies and adaptations.

## Inspect and choose a direction

1. Open the real app through its normal entry, find the rendering code and shared components, and inspect the current screen at the target size. Capture the starting state if the user wants comparisons. Use [the audit checklist](references/signs.md) to locate specific problems.
2. Calibrate the edit to the audit and match the user’s desired character. Polish a screen that already has a coherent design. Use the full set of passes when several layers compete or conflict. Preserve working flows, data, meaning, and established brand decisions.
3. Describe the direction in terms of the product, its character, its visual world, one or two places where the real content earns emphasis, and one recurring detail drawn from the product. Share substantial direction choices before a redesign. Proceed with a reasonable choice when implementation is already requested and no consequential choice needs clarification. For a critique-only request, report findings without editing.

## Apply the passes

Work through spacing, color, icons, copy, typography, layout, details, visuals, and motion in that order. Check each across the requested screens. Use [the token reference](references/tokens.md) as starting values.

- Establish a spacing rhythm and align labels, icons and values. Give sections more space than the rows inside them.
- Make the hierarchy visible at a glance. Give each screen a focal point and retain a recognizable accent, useful surface contrast, and a clear selected state. Reduce competing emphasis around those elements. Use the existing icon family and text roles.
- Use concise, product-specific labels. Give the primary number or chart the strongest treatment, preserve localized formatting and align comparable figures. Reduce repeated emphasis and decorative containers.
- Let content provide the character. A dashboard can get its signature from a chart, progress track, or ledger structure backed by real data. A marketing hero may benefit from a specific visual. Read [visual guidance](references/visuals.md) and [examples](references/refs.md) when relevant.
- Keep feedback motion that explains a change, such as selection or progress. Check focus, empty and error states, contrast, and the effect of longer strings.

## Match the platform

- **Jetpack Compose:** Read [the Android workflow](references/android.md). Use existing routes, theme roles, and native controls. Verify the installed app with a device or emulator.
- **Web:** Read [detailed web passes](references/web-passes.md), and [RTL guidance](references/rtl.md) when relevant. For a live site without source, use a browser or run `node <skill folder>/scripts/snapshot.mjs <url> <output.html>` with Playwright available, then compare the snapshot to the live view. Use available screenshot evidence when source and runtime are inaccessible. Create the optional Playwright/ffmpeg story video only when requested.

## Verify and show the result

Repeat the same interaction in the updated build. For comparisons, keep the device, theme, language, font scale, data, selection and scroll position fixed. Inspect the captured PNGs before handing them over and name anything the screenshots or checks did not cover.
