# Native Android workflow

Use the app's real launch activity and the visible navigation controls. Read the layout, theme, and state at the observed destination before changing components shared with other routes. Use `dp` for spacing, `sp` for type, and keep tap targets at least 48 dp. Honor system insets, large font scales, theme variants, and Compose's logical start/end in RTL. Keep interactive semantics, headings, and test tags used by existing tests.

For a repeated screen capture:

1. Check existing AVDs and connected devices. Use a dedicated test device for fixtures or **any** action that modifies app data. Follow local rules for acquiring or cleaning up images and AVDs.
2. Build the baseline and edited APKs from known revisions. Use synthetic fixtures from the project or enter the same transactions through the app. Preserve that state across APK installs where practical.
3. Navigate to each screen. Wait for the selected state and animations to settle, then run `adb -s <serial> exec-out screencap -p > <screen>.png`. Inspect the files and verify the expected screen and data. Follow the same steps for both builds.
4. Revisit controls affected by the edit and check a minimum supported and recent Android version when the available test setup permits. For pinned content, confirm both scroll boundaries and system bars. For buttons, check that the entire target remains reachable with the keyboard and at larger font scales.
