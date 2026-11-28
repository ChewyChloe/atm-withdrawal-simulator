---
name: ATM Terminal Clarity Interface
colors:
  surface: '#061426'
  surface-dim: '#061426'
  surface-bright: '#2d3a4e'
  surface-container-lowest: '#020e21'
  surface-container-low: '#0e1c2f'
  surface-container: '#132033'
  surface-container-high: '#1d2a3e'
  surface-container-highest: '#28354a'
  on-surface: '#d6e3fe'
  on-surface-variant: '#bbcac3'
  inverse-surface: '#d6e3fe'
  inverse-on-surface: '#243145'
  outline: '#85948e'
  outline-variant: '#3c4a44'
  surface-tint: '#3fdeb7'
  primary: '#42e0ba'
  on-primary: '#00382c'
  primary-container: '#00c49f'
  on-primary-container: '#004b3b'
  inverse-primary: '#006b56'
  secondary: '#97cbff'
  on-secondary: '#003354'
  secondary-container: '#005181'
  on-secondary-container: '#8cc4fb'
  tertiary: '#81d3ff'
  on-tertiary: '#003549'
  tertiary-container: '#54b8e9'
  on-tertiary-container: '#004761'
  error: '#ffb4ab'
  on-error: '#690005'
  error-container: '#93000a'
  on-error-container: '#ffdad6'
  primary-fixed: '#63fbd3'
  primary-fixed-dim: '#3fdeb7'
  on-primary-fixed: '#002018'
  on-primary-fixed-variant: '#005140'
  secondary-fixed: '#cee5ff'
  secondary-fixed-dim: '#97cbff'
  on-secondary-fixed: '#001d33'
  on-secondary-fixed-variant: '#004a77'
  tertiary-fixed: '#c3e8ff'
  tertiary-fixed-dim: '#79d1ff'
  on-tertiary-fixed: '#001e2c'
  on-tertiary-fixed-variant: '#004c68'
  background: '#061426'
  on-background: '#d6e3fe'
  surface-variant: '#28354a'
  screen-canvas: '#070F1A'
  surface-base: '#0B192C'
  surface-raised: '#13233A'
  surface-active: '#1C3558'
  secure-green: '#2A9D8F'
  warning-amber: '#FFB703'
  danger-crimson: '#D63C3D'
  text-primary: '#FFFFFF'
  text-secondary: '#A8BFD8'
  text-muted: '#627B9B'
  touch-highlight: '#38E1BF'
typography:
  display-currency:
    fontFamily: Space Grotesk
    fontSize: 56px
    fontWeight: '700'
    lineHeight: 64px
    letterSpacing: -0.02em
  display-currency-mobile:
    fontFamily: Space Grotesk
    fontSize: 36px
    fontWeight: '700'
    lineHeight: 44px
    letterSpacing: -0.01em
  headline-lg:
    fontFamily: Space Grotesk
    fontSize: 36px
    fontWeight: '600'
    lineHeight: 44px
  headline-lg-mobile:
    fontFamily: Space Grotesk
    fontSize: 26px
    fontWeight: '600'
    lineHeight: 34px
  headline-md:
    fontFamily: Space Grotesk
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
  body-lg:
    fontFamily: Public Sans
    fontSize: 20px
    fontWeight: '500'
    lineHeight: 28px
  body-md:
    fontFamily: Public Sans
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
  body-sm:
    fontFamily: Public Sans
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
  label-keypad:
    fontFamily: Space Grotesk
    fontSize: 32px
    fontWeight: '700'
    lineHeight: 36px
  label-btn:
    fontFamily: Public Sans
    fontSize: 18px
    fontWeight: '600'
    lineHeight: 24px
    letterSpacing: 0.02em
  label-data:
    fontFamily: JetBrains Mono
    fontSize: 16px
    fontWeight: '500'
    lineHeight: 20px
    letterSpacing: 0.05em
  label-security:
    fontFamily: JetBrains Mono
    fontSize: 12px
    fontWeight: '600'
    lineHeight: 16px
    letterSpacing: 0.08em
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 1.5rem
  margin: 2rem
  space-xs: 0.5rem
  space-sm: 0.75rem
  space-md: 1.25rem
  space-lg: 2rem
  space-xl: 3rem
---

## Brand & Style

This design system delivers an ultra-legible, secure, and stress-free ATM experience tailored for physical touchscreen kiosks under harsh ambient conditions (glare, varying sun angles, public viewing angles, and hasty pedestrian interactions).

### Design Philosophy & Aesthetic
- **Atmosphere & Style:** Modern High-Contrast Utility with Apple-grade clarity and ATM hardware ergonomics. It merges deep slate-navy backdrops with high-luminance active touch targets, ensuring zero visual ambiguity.
- **Emotional Intent:** Unwavering trust, spatial reassurance, physical safety, and cognitive ease. Users under time pressure or physical exposure feel confident, oriented, and guarded against errors or shoulder-surfing.
- **Accessibility Principles:**
  - Standardized physical touch targets (minimum 64×64 physical tap areas).
  - High-contrast visual thresholds meeting and exceeding WCAG AAA standards for critical transactional values.
  - Generous horizontal and vertical separation to prevent mis-taps on resistive or optical touch panels.
  - Continuous peripheral awareness: prominent timeout countdowns and privacy-conscious masked balance readouts.

## Colors

The color palette is engineered specifically for anti-glare terminal screens and outdoor illumination challenges. A default dark base reduces eye strain, eliminates backlight bleed, and minimizes light spill that aids shoulder-surfers.

- **Primary (`#00C49F`):** High-visibility luminescent teal/cyan used strictly for positive path forward progression, main confirmation actions, and completed progress milestones.
- **Secondary (`#1E6091`):** Deep oceanic trust blue utilized for structural keypads, standard navigation tiles, and functional selection containers.
- **Tertiary (`#40A8D8`):** Atmospheric terminal cyan for peripheral contextual badges, secondary selection strokes, and currency tags.
- **Neutral (`#0B192C`):** Dense blue-slate foundation that absorbs outdoor glare while preserving chromatic vibrancy.
- **Safety & Diagnostic Accents:**
  - `secure-green` (`#2A9D8F`): Visual lock confirmations, encrypted chip-card status, and cash dispenser safety lights.
  - `warning-amber` (`#FFB703`): Session timeout countdown bars, denomination warnings, and fee disclosures.
  - `danger-crimson` (`#D63C3D`): Cancel operations, immediate card return alerts, and input clearing.

## Typography

The typographic hierarchy prioritizes rapid scannability from an arm's-length standing distance (50–80 cm) across varying user heights.

- **Numerals & Display Headlines (`Space Grotesk`):** Clean, open apertures prevent character misreading under motion or poor lighting. All currency outputs (`display-currency`) use tabular alignment so numbers never jitter during calculation.
- **Transactional Guidance (`Public Sans`):** Selected for its high legibility, robust x-height, and neutral clarity. It renders instructions directly without typographic distraction.
- **Technical & Security Data (`JetBrains Mono`):** Applied to transaction references, card masking (`•••• •••• •••• 8821`), countdown timers, and cryptographic terminal tokens.

## Layout & Spacing

ATM touchscreen layouts are structured around ergonomic interaction zones based on physical human reach envelopes.

### Layout Philosophy & Screen Architecture
- **Grid Architecture:** 12-column responsive fluid grid pinned within fixed screen zones:
  - **Top Banner (80px–96px):** System status, physical card safety status, language switcher, and global session countdown alert.
  - **Interaction Stage (Flex/Dominant):** High-priority central or dual-column cash selection cards. Dual-column layouts place standard presets ($1,000, $3,000, $5,000, etc.) in direct thumb/reach alignment on both margins.
  - **Bottom Security Dock (100px):** Permanent cancel, back, and audio assist buttons anchored to fixed corners to avoid hunting.
- **Physical Touch Target Minimums:**
  - Standard action tiles: minimum 80px vertical height.
  - Quick-pick currency tiles: minimum 96px vertical height.
  - Primary bottom confirmation: minimum 72px height spanning full interactive column widths.
- **Spacing Rhythm:**
  - Elements have generous `space-md` (1.25rem) to `space-lg` (2rem) separation to completely prevent accidental adjacent presses.

## Elevation & Depth

To avoid blur rendering penalties and visual mud on anti-glare screen treatments, visual depth is achieved through **tonal layering combined with luminous micro-borders** rather than heavy drop shadows.

- **Level 0 (Screen Foundation):** `#070F1A` solid anti-glare tone.
- **Level 1 (Base Panels & Inactive Containers):** `#0B192C` bordered with `1px solid rgba(255, 255, 255, 0.08)`.
- **Level 2 (Interactive Tiles & Keypad Buttons):** `#13233A` with a top inset highlight of `1px solid rgba(255, 255, 255, 0.15)` to give physical tactile volume.
- **Level 3 (Focused & Active Selection):** `#1C3558` illuminated by a crisp `2px solid #00C49F` border and an ambient inner glow `inset 0 0 16px rgba(0, 196, 159, 0.15)`.
- **Level 4 (Modals & Emergency Warning Overlays):** `#070F1A` framed by a prominent `2px solid #FFB703` boundary and heavy backdrop dimming (`rgba(2, 4, 10, 0.85)`).

## Shapes

The design system utilizes rounded geometric profiles (`roundedness: 2`, base radius `0.5rem` / `8px`, with large touch targets at `1rem` / `16px`). This geometry establishes clear physical containment for buttons and tiles, separating actionable regions from informational background cards while maintaining modern industrial precision.

## Components

### 1. Fast-Cash Selection Tiles (Cards)
- **Container:** Elevated surface `#13233A` with 16px radius, minimum 110px height.
- **Typography:** Value displayed in `Space Grotesk` 32px bold, secondary currency unit in `14px` muted cyan.
- **Interaction Feedback:** Upon physical touch, instant change to `#1C3558` background with a 2px `#00C49F` border and an immediate 40ms acoustic/visual confirmation flash.

### 2. Action Buttons (Primary, Secondary, Danger)
- **Primary Confirm ("Withdraw Cash", "Confirm"):** Background `#00C49F`, text `#070F1A` (`label-btn`), height 72px, radius 16px. High contrast enables unambiguous identification in under 200ms.
- **Secondary Actions ("Other Amount", "Change Account"):** Background `#13233A`, border `1.5px solid #40A8D8`, text `#FFFFFF`.
- **Danger ("Cancel & Eject Card"):** Border `1.5px solid #D63C3D`, background `rgba(214, 60, 61, 0.12)`, text `#FF6B6B`. Anchored at bottom-left across every transaction screen.

### 3. Step-by-Step Progress Tracker
- **Placement:** Positioned immediately below the top system banner.
- **Structure:** Segmented bar showing 3 to 4 sequential stages (e.g., `Authenticate` → `Select Amount` → `Processing` → `Collect Cash & Card`).
- **States:**
  - Completed: Solid `#00C49F` indicator with checkmark icon.
  - Active: `#00C49F` text label with glowing progress pill bar.
  - Future: Neutral slate `#13233A` with muted gray text.

### 4. Session Timeout & Privacy Alert Indicator
- **Display:** Persistent circular or linear bar counter displaying remaining interaction seconds (`JetBrains Mono` 16px).
- **Grace Threshold:** When timer reaches < 15 seconds, the ambient frame pulses in `warning-amber` (`#FFB703`), accompanied by a clear modal alert: "Need more time?" with an oversized "Continue Transaction" target.
- **Privacy Masking:** All account numbers, balances, and entered PINs automatically mask with delayed glyph replacement (`•••• 5000`). A physical "Eye" toggle requires sustained hold to reveal.

### 5. On-Screen Security Keypad & Input Fields
- **Keypad Matrix:** Symmetrical 3×4 numerical grid with dedicated tactile button spacing (`space-md`). Keycaps feature dual-labeling (large numeral + Braille indicator symbol support).
- **Input Fields:** Generous 72px tall container, centered cursor, `#070F1A` recessed surface, high-contrast white digits in 36px monospace.