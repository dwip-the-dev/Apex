---
name: APEX Browser
description: A quiet, privacy-forward Android browser built around clear navigation and trustworthy controls.
colors:
  primary: "#8FD8B6"
  primary-dark: "#173D30"
  neutral-bg: "#111318"
  neutral-surface: "#1B1E24"
  neutral-raised: "#252932"
  neutral-text: "#F3F4F6"
  neutral-muted: "#B6BBC4"
  outline: "#3C424C"
  error: "#E87979"
typography:
  title:
    fontFamily: "Roboto, sans-serif"
    fontSize: "20sp"
    fontWeight: 600
  body:
    fontFamily: "Roboto, sans-serif"
    fontSize: "16sp"
    fontWeight: 400
  label:
    fontFamily: "Roboto, sans-serif"
    fontSize: "14sp"
    fontWeight: 500
rounded:
  control: "16dp"
  search: "24dp"
  panel: "20dp"
spacing:
  xs: "4dp"
  sm: "8dp"
  md: "16dp"
  lg: "24dp"
  xl: "32dp"
components:
  address-field:
    backgroundColor: "{colors.neutral-raised}"
    textColor: "{colors.neutral-text}"
    rounded: "{rounded.search}"
    height: "52dp"
  primary-action:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.neutral-bg}"
    rounded: "{rounded.control}"
    height: "48dp"
---

# Design System: APEX Browser

> **2026 UI direction:** Apple/iOS-inspired browser chrome — floating translucent
> capsule address field with a hairline border, soft chrome fade into the page,
> large bold screen titles, grouped rounded cards with generous spacing, and a
> horizontal-ellipsis menu button. The graphite/mint palette below stays the
> brand; layout and surface treatment follow iOS Safari conventions.

## Overview

**Creative North Star: The Quiet Launchpad**

APEX should feel like a dependable Android tool: fast to scan, easy to reach, and calm enough that the page remains the focus. Privacy is communicated through a clear status signal and useful controls, not through purple locks or decorative effects.

The home screen starts with search, then gives saved and recent places a direct route back into browsing. Browser chrome uses one compact Material surface with a flexible address field and a small set of high-value actions. Dark graphite is the default reading environment; the system light theme remains supported.

**Key Characteristics:**
- Search is the home-screen primary action.
- One restrained mint accent indicates enabled privacy or primary action.
- Browser chrome stays visually quiet and does not cover the page.
- Saved and recent destinations are useful, legible, and compact.

## Colors

Graphite neutrals carry most of the interface. Mint is reserved for selected actions and verified active privacy status.

### Primary
- **Soft Mint** (`#8FD8B6`): Primary action and active privacy state only.
- **Deep Mint Surface** (`#173D30`): Subtle selected containers in dark mode.

### Neutral
- **Graphite Ground** (`#111318`): Dark app background.
- **Raised Graphite** (`#1B1E24`): Main surface for search and panels.
- **Elevated Graphite** (`#252932`): Inputs, selected states, and raised controls.
- **Warm White** (`#F3F4F6`): Main dark-theme text.
- **Quiet Silver** (`#B6BBC4`): Supporting text; keep readable against its surface.
- **Graphite Outline** (`#3C424C`): Separators and subtle borders.
- **Error Rose** (`#E87979`): Permission and load errors.

**The Mint Signal Rule.** Mint means an active selection or protection state. Never use it as ambient decoration.

## Typography

**Display Font:** Roboto (system sans)
**Body Font:** Roboto (system sans)
**Label/Mono Font:** System sans; no decorative mono labels.

**Character:** Familiar Android typography with clear scale and comfortable reading. Use theme roles so user font scaling is respected.

### Hierarchy
- **Title:** medium/semibold, 20sp; screen headings and key dashboard values.
- **Body:** regular, 16sp; addresses, suggestions, and explanatory text.
- **Label:** medium, 14sp; toolbar controls and metadata.

## Layout

Use a 4/8/16/24/32dp spacing rhythm. On phones, the bar is a single 52dp row below status insets. Keep back, address, reload/stop, tabs, and menu reachable with 48dp touch targets; address gets flexible width. Suggestions appear in a separate surface beneath the bar and never overlap the search field. The home screen is vertically scrollable, begins with a large search field, then a compact saved-destination grid, privacy status, and recent history. On expanded widths, content uses a centered max-width column rather than stretching tiles across the full display.

## Elevation & Depth

Prefer Material tonal layering over blur. Surfaces separate through small tonal steps and occasional outlines; avoid shadows except where Material components already use them for clear elevation.

## Shapes

Use a consistent rounded system: 16dp for buttons and tiles, 24dp for search fields, and 20dp for larger grouped surfaces. Avoid nesting multiple rounded translucent containers.

## Components

### Browser bar
- One flexible address/search field is the visual center.
- Back is always visible; forward is omitted from the compact phone row and remains reachable in browser history/menu if needed.
- Exactly one loading action is shown: stop while loading, reload when idle. Do not show a second clear X unless the field contains editable text.
- Tabs use a compact count badge; private mode gets a subtle mint-tinted badge.
- Menu and Shields use consistent 48dp targets with visible content descriptions.

### Search suggestions
- Separate anchored surface, with vertical gap from the toolbar.
- Search suggestion first, then bookmark/history matches; highlight type through a simple leading icon and secondary URL.
- Dismiss after selection, submit, or Back.

### Home dashboard
- Search field first.
- Saved destinations next, with an explicit add action.
- Privacy summary presents real counts and links to the Shields panel.
- Recent history is labeled and remains separate from private browsing.

### Permission prompt
- Name the requesting site and requested device capability.
- Offer explicit Allow and Block actions. Grant only the device source Android and the user approved.

## Do's and Don'ts

### Do:
- **Do** use Material 3 color roles and respect light/dark theme.
- **Do** use minimum 48dp interactive targets.
- **Do** keep address suggestions below the browser bar.
- **Do** use a subtle top fade only as a transition into the page; never capture GeckoView into the blur layer.

### Don't:
- **Don't** use purple as the default privacy accent.
- **Don't** stack a back arrow, reload X, clear X, and multiple locks without distinct jobs.
- **Don't** place suggestions over the address field or keyboard.
- **Don't** claim tracker, ad, or media protection that the engine did not enforce.
