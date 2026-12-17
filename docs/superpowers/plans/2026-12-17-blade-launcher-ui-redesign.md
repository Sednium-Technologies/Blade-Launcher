# Blade Launcher UI Redesign

Status: implementation started; responsive instance metadata is the first delivered slice.

## Progress

- Added compact Minecraft version, loader, and Java runtime metadata to the mobile launch panel.
- Added the same metadata to the expanded-width launch panel.
- The broader navigation, instance dashboard, and Performance Center redesign remain planned, not implemented.

## Goal

Give Blade Launcher a distinctive, polished interface across Android phones, tablets, and desktop-sized windows. Keep the launcher fast, readable, keyboard/controller friendly, and recognizably Blade rather than cloning another launcher.

## Reference patterns

- FastClient: a clear profile selection and Play action, with useful destinations for mods, packs, cosmetics, social features, and play statistics.
- Millida Mobile: a focused mobile-first launcher flow, plus meaningful appearance customization.
- Zalith: retain the useful foundations already present in Blade, including responsive layouts, instance-specific settings, plugin support, and configurable home content.
- Dawn: use its clear category navigation and focused content panels as an interaction reference where appropriate. Its desktop launcher model is not assumed to be a Minecraft launcher feature-for-feature.

Reference pages:
- https://fastclient.net/
- https://www.millida.net/en/launcher/android
- https://www.millida.net/en/docs/launcher/customization
- https://dawnlauncher.com/en/guide

## Current Blade UI observations

- The launcher already has a portrait/landscape split in `LauncherScreen.kt`.
- Portrait uses an account header, configurable content area, and bottom launch bar.
- Landscape uses a content area and a right-side account/version/launch panel.
- Main navigation and task drawer live in `MainScreen.kt`.
- Settings use Material 3 and already support theme selection.
- The custom Markdown home page is a useful extension point and should remain supported.
- The current home screen is functional, but the primary game instance and launch workflow do not yet feel like a cohesive instance dashboard.

## Proposed experience

### Shared design language

- Dark-first neutral surfaces with one restrained Blade accent; preserve user-selectable light/dark and theme options.
- Strong hierarchy: large instance/version title, clear section labels, compact secondary metadata.
- Use a readable sans-serif for general UI and monospace only for technical metadata such as versions, loader IDs, FPS, RAM, and paths.
- Consistent spacing, rounded geometry, restrained borders, subtle motion, and deliberate empty/loading/error states.
- No decorative UI clutter. Every card should expose information or an action.

### Desktop and tablet

1. A persistent left navigation rail for Home, Instances, Mods, Modpacks, Multiplayer, Downloads, and Settings.
2. A central workspace whose content changes with the selected section.
3. A right-side instance panel with selected instance, Minecraft version, loader, Java runtime, memory allocation, renderer, and a prominent Play action.
4. Instance cards with last-played/loader metadata and quick actions.
5. Search and filters for instances and installed content.
6. Keep keyboard navigation and sensible minimum window widths.

### Mobile

1. A compact top bar with account and task status.
2. A strong selected-instance hero card with version/loader metadata and one dominant Play action.
3. Bottom navigation for the most common destinations.
4. Instance selection and secondary actions in bottom sheets rather than crowded dropdowns.
5. Keep the home content area scrollable and preserve custom home pages.
6. Make touch targets comfortable and avoid desktop-only hover interactions.

### First-class instance dashboard

Each instance should expose:
- Minecraft version and loader
- Java runtime and RAM allocation
- Renderer and graphics API
- Enabled mod count and detected rendering pipeline
- Per-instance performance profile
- Open folder, edit settings, duplicate/export, and launch actions

### Performance Center

A dedicated surface should show:
- Detected GPU vendor and renderer
- Android/OS and device memory information where available
- Selected renderer and why it was selected
- Renderer compatibility warnings and confirmed failure history
- Performance-pack status and mod conflicts
- Diagnostics export

Do not display estimated FPS or claim a renderer is faster without measured benchmarks.

## Implementation sequence

1. Extract shared design tokens and reusable navigation/instance components without changing navigation behavior.
2. Redesign the home/instance selection experience for mobile and desktop using the existing navigation keys.
3. Introduce the instance dashboard and compact performance summary.
4. Refresh settings pages with search, clearer grouping, and concise technical summaries.
5. Add polished loading, empty, error, and first-run states.
6. Validate portrait, landscape, tablet, desktop window sizes, accessibility, and Compose performance.

## Non-goals

- Do not copy competitor source code, branding, illustrations, or exact layouts.
- Do not remove the custom Markdown home page.
- Do not combine unrelated actions into one oversized settings page.
- Do not make cloud/social features prerequisites for launching offline.
- Do not add expensive animated 3D scenes as a default home background.

## Acceptance criteria

- The primary launch action is obvious within one glance on phone and desktop.
- Users can identify and switch the active instance without opening deep settings.
- The same information architecture works across compact and expanded widths.
- Existing settings, navigation, custom home page, account flow, task drawer, and launch checks continue to work.
- No meaningful regression in startup time, scrolling, or memory use.
