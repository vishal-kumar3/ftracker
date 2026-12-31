# Design tokens

Source of truth: Figma "ftracker — Redesign 2026 Vishal" (variables and styles). The same names are used on both platforms:

| Figma | Android | Web |
| --- | --- | --- |
| `surface/canvas` (Theme) | `c_surface_canvas` | `--c-surface-canvas` |
| `lapis/600` (Primitives) | `p_lapis_600` | `--p-lapis-600` |

Semantic colours alias primitives, exactly like Figma. Android swaps them with `values-night/colors.xml`; web swaps them in the `prefers-color-scheme: dark` block of `web/src/app.css`.

`web/src/designTokens.test.ts` is the guard. It asserts that:

- both platforms define 69 primitives and 55 semantic colours with identical resolved hex, in light and dark;
- all 16 Figma contrast pairs are at least 4.5:1 and within 0.2 of Figma's ratio.

## Counts

| Group | Count | Android | Web |
| --- | --- | --- | --- |
| Primitives | 69 | `p_*` in `values/colors.xml` | `--p-*` |
| Theme (Light/Dark) | 55 | `c_*` in `values{,-night}/colors.xml` | `--c-*` |
| Dimensions (space 11, radius 6, size 2) | 19 | `values/dimens.xml` (`space_*`, `radius_*`, `size_*`) | `--space-*`, `--radius-*`, `--size-*` |
| Motion (6 durations, 5 easings, 2 springs) | 13 | `values/integers.xml`, `res/interpolator/motion_ease_*.xml` | `--motion-duration-*`, `--motion-ease-*` |
| Text styles | 20 | `TextAppearance.Ftracker.*` in `values/styles.xml` | `.text-*` in `app.css` |
| Elevation | 3 (web) | none (see Unmapped) | `--elevation-1..3` |

Fonts are bundled for offline use. Android and web both use Geist (400, 500, 600) under SIL OFL (`assets/licenses/OFL-Geist.txt`, `web/public/fonts/OFL-Geist.txt`). Geist has no italic, so `Display.Italic` is Medium upright. The web bundles Geist as two subsets (Latin and Latin Extended, which holds ₹) and keeps Instrument Serif for display headings; IBM Plex is gone.

The web v3 shell (`--v3-*` in `app.css`: Figma "v3 Color" plus the Geist text styles) is web-only for now. The parity test covers only `--p-`/`--c-` against `colors.xml`, so `--v3-*` names are outside it. `web/src/v3Tokens.test.ts` checks that every v3 colour resolves in both modes and that text pairs keep AA contrast.

## Type

Display, Money, Title, Body, Label, Eyebrow and Caption all use Geist (Android). Money, Title, Body and Label sizes are `.L`, `.M`, `.S` (Money also has `.Hero` and `.Cents`).

Material 3 type roles are mapped in `Theme.Ftracker.Base`, so layouts use `?attr/textAppearance*` and Material widgets (buttons, chips, text fields) pick up the new type through the theme.

| M3 role | Ftracker style |
| --- | --- |
| displayLarge / Medium / Small | Display.XL / Display.L / Display.M |
| headlineLarge / Medium / Small | Display.L / Display.M / Title.L |
| titleLarge / Medium / Small | Title.L / Title.M / Title.S |
| bodyLarge / Medium / Small | Body.L / Body.M / Body.S |
| labelLarge / Medium / Small | Label.L / Label.M / Label.S |

## Material role mapping (`Theme.Ftracker.Base`)

| M3 role | Token |
| --- | --- |
| `colorPrimary` / `colorOnPrimary` | `c_accent_default` / `c_text_on_accent` |
| `colorPrimaryContainer` / `On` | `c_accent_subtle` / `c_accent_on_subtle` |
| `colorSecondary` | `c_brand_marigold` |
| `colorSecondaryContainer` / `On` | `c_accent_subtle` / `c_accent_on_subtle` |
| `colorTertiary` / `Container` | `c_money_credit` / `c_money_credit_subtle` |
| `colorError` / `Container` | `c_status_overdue` / `c_status_overdue_subtle` |
| `colorSurface`, `android:colorBackground` | `c_surface_canvas` |
| `colorSurfaceContainer*` | `c_surface_raised` (High: `c_surface_overlay`, Highest: `c_surface_sunken`) |
| `colorSurfaceVariant` | `c_surface_sunken` |
| `colorOnSurface` / `OnSurfaceVariant` | `c_text_primary` / `c_text_secondary` |
| `colorOutline` | `c_text_tertiary` (keeps 3:1 non-text contrast on text fields) |
| `colorOutlineVariant` | `c_border_strong` |
| `colorSurfaceInverse` / `On` | `c_surface_inverse` / `c_text_inverse` |

Money: credit is green (`c_money_credit`). Debit is neutral ink (`c_money_debit`, a design decision). The sign and label carry the meaning, and colour is never the only signal.

## Colours

Primitives (steps per ramp):

| Ramp | Steps |
| --- | --- |
| `lapis` | 50, 100, 200, 300, 400, 500, 600, 700, 900, 950 |
| `marigold` | 100, 300, 400, 500, 700, 900 |
| `paper` | 0, 25, 50, 100, 200, 300, 400, 500, 600, 800, 900 |
| `ink` | 50, 100, 200, 300, 500, 600, 700, 750, 800, 850, 900, 950 |
| `green` | 50, 300, 500, 600, 900 |
| `red` | 50, 300, 500, 600, 900 |
| `teal` | 50, 300, 700, 900 |
| `rose` | 50, 300, 700, 900 |
| `violet` | 50, 300, 700, 900 |
| `coral` | 50, 300, 700, 900 |
| `slate` | 50, 300, 700, 900 |

Theme colours (resolved hex):

| Android | Web | Light | Dark |
| --- | --- | --- | --- |
| `c_surface_canvas` | `--c-surface-canvas` | `#F6F4EF` | `#0E1017` |
| `c_surface_raised` | `--c-surface-raised` | `#FFFFFF` | `#161A24` |
| `c_surface_sunken` | `--c-surface-sunken` | `#EEEBE4` | `#1D2230` |
| `c_surface_overlay` | `--c-surface-overlay` | `#FFFFFF` | `#1F2433` |
| `c_surface_inverse` | `--c-surface-inverse` | `#11141D` | `#ECEEF4` |
| `c_surface_hero` | `--c-surface-hero` | `#151A3A` | `#151A3A` |
| `c_border_subtle` | `--c-border-subtle` | `#E2DED5` | `#262C3B` |
| `c_border_strong` | `--c-border-strong` | `#CCC7BC` | `#353C4F` |
| `c_text_primary` | `--c-text-primary` | `#1A1A17` | `#ECEEF4` |
| `c_text_secondary` | `--c-text-secondary` | `#5A574F` | `#A9AFC2` |
| `c_text_tertiary` | `--c-text-tertiary` | `#6A665D` | `#8A90A5` |
| `c_text_inverse` | `--c-text-inverse` | `#F6F4EF` | `#11141D` |
| `c_text_on_accent` | `--c-text-on-accent` | `#FFFFFF` | `#0E1017` |
| `c_text_on_hero` | `--c-text-on-hero` | `#FFFFFF` | `#ECEEF4` |
| `c_text_on_hero_muted` | `--c-text-on-hero-muted` | `#BAC3FF` | `#BAC3FF` |
| `c_accent_default` | `--c-accent-default` | `#3646C7` | `#8E9BFF` |
| `c_accent_pressed` | `--c-accent-pressed` | `#2A37A3` | `#A9B3FF` |
| `c_accent_subtle` | `--c-accent-subtle` | `#EEF0FF` | `#1E2450` |
| `c_accent_on_subtle` | `--c-accent-on-subtle` | `#2A37A3` | `#BAC3FF` |
| `c_brand_marigold` | `--c-brand-marigold` | `#E29B1F` | `#F5B544` |
| `c_brand_marigold_subtle` | `--c-brand-marigold-subtle` | `#FFF1D6` | `#2B2212` |
| `c_money_debit` | `--c-money-debit` | `#1A1A17` | `#ECEEF4` |
| `c_money_credit` | `--c-money-credit` | `#157A4A` | `#5BCB8C` |
| `c_money_credit_subtle` | `--c-money-credit-subtle` | `#E7F5EC` | `#12291E` |
| `c_status_warning` | `--c-status-warning` | `#8F5A00` | `#F5C060` |
| `c_status_warning_subtle` | `--c-status-warning-subtle` | `#FFF1D6` | `#2B2212` |
| `c_status_overdue` | `--c-status-overdue` | `#B42318` | `#FF8B80` |
| `c_status_overdue_subtle` | `--c-status-overdue-subtle` | `#FDECEA` | `#2E1716` |
| `c_status_duplicate` | `--c-status-duplicate` | `#0E6A80` | `#6CCFE3` |
| `c_status_duplicate_subtle` | `--c-status-duplicate-subtle` | `#E4F4F8` | `#112A31` |
| `c_status_success` | `--c-status-success` | `#157A4A` | `#5BCB8C` |
| `c_swipe_approve` | `--c-swipe-approve` | `#157A4A` | `#2E9E68` (`p_green_500`) |
| `c_swipe_discard` | `--c-swipe-discard` | `#B42318` | `#FF8B80` (`p_red_300`) |
| `c_hero_track` | `--c-hero-track` | `#BAC3FF3D` | `#BAC3FF3D` |
| `c_hero_divider` | `--c-hero-divider` | `#FFFFFF33` | `#ECEEF433` |
| `c_hero_pill_bg` | `--c-hero-pill-bg` | `#FFFFFF1F` | `#ECEEF41F` |
| `c_hero_over` | `--c-hero-over` | `#FF8B80` | `#FF8B80` |
| `c_focus_ring` | `--c-focus-ring` | `#4A5BE0` | `#8E9BFF` |
| `c_cat_dining` | `--c-cat-dining` | `#8F5A00` | `#F5C060` |
| `c_cat_dining_bg` | `--c-cat-dining-bg` | `#FFF1D6` | `#2B2212` |
| `c_cat_groceries` | `--c-cat-groceries` | `#157A4A` | `#5BCB8C` |
| `c_cat_groceries_bg` | `--c-cat-groceries-bg` | `#E7F5EC` | `#12291E` |
| `c_cat_transport` | `--c-cat-transport` | `#3646C7` | `#A9B3FF` |
| `c_cat_transport_bg` | `--c-cat-transport-bg` | `#EEF0FF` | `#1E2450` |
| `c_cat_shopping` | `--c-cat-shopping` | `#A3285A` | `#F290B4` |
| `c_cat_shopping_bg` | `--c-cat-shopping-bg` | `#FCEBF1` | `#2D1520` |
| `c_cat_bills` | `--c-cat-bills` | `#0E6A80` | `#6CCFE3` |
| `c_cat_bills_bg` | `--c-cat-bills-bg` | `#E4F4F8` | `#112A31` |
| `c_cat_health` | `--c-cat-health` | `#A8431B` | `#F7A27C` |
| `c_cat_health_bg` | `--c-cat-health-bg` | `#FDEEE6` | `#2E1A12` |
| `c_cat_entertainment` | `--c-cat-entertainment` | `#5B3FB5` | `#B9A3F5` |
| `c_cat_entertainment_bg` | `--c-cat-entertainment-bg` | `#F1ECFD` | `#221A3A` |
| `c_cat_other` | `--c-cat-other` | `#4A5868` | `#A7B3C2` |
| `c_cat_other_bg` | `--c-cat-other-bg` | `#EEF1F4` | `#1C222A` |
| `c_chart_track` | `--c-chart-track` | `#EEEBE4` | `#262C3B` |

## How to add a token

1. Add it in Figma.
2. Add `p_` / `c_` to `values/colors.xml` and `values-night/colors.xml` (semantic colours only need a night entry if the value differs).
3. Add `--p-` / `--c-` to `web/src/app.css` (light and dark blocks).
4. Run `cd web && npm test`. The parity test fails if the names or values differ.

Names must be identical on both platforms.

## Android components

The 2026 component set is in `mobile/`. Home, Inbox, Spends, Accounts, Settings, and nested screens use it (amount, transaction row, triage card, category key, empty state, toast, extended FAB). The gallery still uses the same widgets. Styles are `Widget.Ftracker.*` in `values/styles_components.xml`. Compound views are `com.ftracker.mobile.core.ui.components`. A debug gallery (`ComponentGalleryActivity`) shows every component; launch it with adb (see `mobile/docs/setup.md`). Open sheet uses `Widget.Ftracker.BottomSheet` via `ThemeOverlay.Ftracker.BottomSheetDialog` (`bottomSheetDialogTheme` on the gallery theme).

Structural sizes that are not space/radius/size tokens live only in `values/dimens_components.xml` as `comp_*`.

## Web components

Reusable 2026 components live in `web/src/lib/components/ds/`. They use `app.css` tokens plus `--comp-*` sizes in `ds/components.css` (`calc()` of `--space-*` / `--radius-*` / `--size-icon`). Those sizes mirror Android `dimens_components.xml` and are not new colour tokens, so they are not in the parity table.

Screens still use the older `app.css` primitives. A dev-only gallery at `web/gallery.html` (`/gallery.html` on the Vite server) renders every component state with synthetic data. `vite build` does not bundle it.

## Unmapped

Figma has no equivalent, or there is no platform form:

- Night `c_swipe_approve` is `p_green_500` (`#2E9E68`, about 5.6:1 for `c_text_on_accent` `#0E1017`) and `c_swipe_discard` is `p_red_300` (`#FF8B80`, about 8.4:1). `p_red_500` is about 4.2:1 on that ink, so it is not the night discard. Android stores the hero alphas as `#AARRGGBB`; CSS and this table use `#RRGGBBAA`. `c_hero_over` is about 7.5:1 on `c_surface_hero`.
- `stroke_*`: Figma Dimensions has none. `boxStrokeWidth` 1dp/2dp and `dividerThickness` 1dp stay literal.
- Android `elevation_*`: Figma elevation is two-layer shadows only, so only web has `--elevation-1..3`.
- Springs (`spring/card` stiffness 380 / damping 0.8, `spring/settle` 500 / 0.75): no XML form, and `androidx.dynamicanimation` is not installed. Card swipe uses `motion_duration_quick` / `motion_duration_standard` and the motion interpolators.
- 12dp card radius (`ShapeAppearance.Ftracker.Section`): no 12dp radius token.
- Budget row 140dp: no token.
- `colorOnSecondary` (uses `p_ink_950`) and `colorPrimaryInverse` (`role_primary_inverse`): Material roles with no Figma token.
- Colour literals: none remain outside `colors.xml` / `app.css`. The old `brand_*`, `finance_*` colours and the `Color.parseColor` / hex gate in Kotlin, drawables, colour selectors, `styles.xml` and layouts are all empty.
- Radius tokens 18 (`radius_tile`), 24 (`radius_group`), 32 (`radius_xl`, sheets) and `radius_full` (buttons). Component radii 12 / 16 and sizes 14 / 18 / 22 / 28 / 36 / 44 / 52 / 56 / 72 / 80 / 112 are `comp_*` dimens in `dimens_components.xml`. Figma components drift from the radius variables (6/10/14/20/28). Weighted children use a literal `0dp` width so lint does not flag `InefficientWeight`.
- Elevation 2 / 3 shadows (triage card, toast): flat surfaces. The triage card uses a `c_border_subtle` stroke. The toast uses the inverse surface, compact 4dp vertical padding, a 48dp Undo/Retry action, and a countdown hairline on undo. Swipe horizontally or down, or tap the message, to dismiss. One toast at a time; error toasts stay until dismiss or Retry.
- Uncategorised chip dashed border: solid 1dp `c_border_strong`. `MaterialShapeDrawable` cannot dash. The tag icon and the label carry the meaning.
- Switch 46×28: MaterialSwitch stays 52×32. Only the colours are restyled (`Widget.Ftracker.Switch`).
- Input height 52: 14 snapped to `space_16` gives the Material 3 height of 56. The label is a `Label.M` TextView above the field (`hintEnabled=false`).
- Bottom nav top border: a `MaterialDivider` of `comp_stroke` above the pill nav (`activity_main.xml`). The gallery shows the same divider.
- Nav badge text: Figma `text/primary` fails dark contrast on marigold. `Widget.Ftracker.Badge` uses `colorOnSecondary` (`p_ink_950`). `Theme.Ftracker.Base` sets `badgeStyle` to that widget. Inbox uses it for the waiting count.
- Category key (4-184): fixed `comp_category_key_height`; the shortcut and the 20dp selected check share a `top|end` overlay so selecting never resizes the key. Selected = `c_accent_subtle` fill, 2dp `c_accent_default` stroke, `c_accent_on_subtle` label.
- Category key “Likely” badge: the card has `marginTop` `space_12` inside a FrameLayout so the badge stays inside the bounds.
- Triage swipe reveal: `TriageCardView.setSwipeProgress(-1..1)` moves the card and rotates it up to ±4° over `comp_swipe_rotate_distance` (120dp), skipped when animators are off. Inbox card review drives that from `InboxSwipeFrameLayout`. Compact rows paint `c_swipe_approve` / `c_swipe_discard` in `InboxItemTouchCallback`. `comp_fab_clearance` (96dp) keeps the Home list above the extended FAB.
- Motion number roll is out of scope. Amount text is set with no animation. Springs stay unmapped.
- Vector icons keep a 24dp intrinsic size (stroke 1.75, round caps and joins, white stroke so layouts can tint). Layouts size them with `comp_icon_*`.

Figma page 03 and board E1 exist and agree with the Motion values used here.

### Web (component layer)

Kept separate from the Android list so the two PRs can edit Unmapped without colliding.

- `--comp-*` (12/16/24 radii, 10–112 control sizes, 1.5px alert stroke, 3px countdown) are component sizes, not tokens. Web writes them as `calc()` in `ds/components.css`.
- Web draws the dashed Uncategorised border, elevation 2/3, and the 46×28 switch directly. Android approximates those.
- Number roll and springs are still unmapped. Toast hold stays `TOAST_HOLD_MS = 5000` in JS, matching `--motion-duration-toast-hold`.
- Figma page 02 (web boards) was not readable via MCP. Components fill their container; desktop layout is left to the screen PRs.
