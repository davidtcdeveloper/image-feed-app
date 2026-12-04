---
name: localization
description: >-
  Multiplatform localization guidelines, typed AppError mapping, platform string tables,
  native number/date formatters, and RTL directional layout standards across Android and Apple platforms.
  Use when adding or refactoring UI strings, errors, plurals, or formatted metrics.
---

# Multiplatform Localization Architecture

## 1. Zero Hardcoded Strings

- Hardcoded user-visible text in Compose or SwiftUI is prohibited. Externalize all labels, titles, errors, actions, and accessibility strings:
  - **Android**: [`strings.xml`](../../../androidApp/src/main/res/values/strings.xml), [`core-ui/strings.xml`](../../../android/core-ui/src/main/res/values/strings.xml) (plus `plurals.xml` under `android.nonTransitiveRClass=true`), and [`feature-details/strings.xml`](../../../android/feature-details/src/main/res/values/strings.xml).
  - **Apple**: [`Localizable.xcstrings`](../../../iosApp/iosApp/Localizable.xcstrings).
- **Exceptions**: API topic slugs (`"nature"`, `"travel"`), logging, analytics IDs, and SF Symbol / Material icon names.

## 2. Typed Error Mapping

Never construct raw user-facing error strings in shared code:
- **Shared Model**: [`AppError`](../../../core/model/src/commonMain/kotlin/com/example/imagefeed/model/AppError.kt) (`Network`, `Timeout`, `NotFound`, `Server(code)`, `Unknown(rawMessage)`).
- **Mapping**: Map network/HTTP exceptions in [`AppErrorMapper`](../../../core/network/src/commonMain/kotlin/com/example/imagefeed/core/network/AppErrorMapper.kt).
- **Platform Resolution**: Resolve strings via [`AppErrorLocalization.kt`](../../../android/core-ui/src/main/java/com/example/imagefeed/android/util/AppErrorLocalization.kt) on Android and [`AppErrorLocalization.swift`](../../../iosApp/iosApp/DesignSystem/AppErrorLocalization.swift) on Apple.

## 3. Interpolation & Pluralization

- **Android XML**: Positional tokens (`%1$s`, `%1$d`, `%1$f`) and `<plurals>` via `pluralStringResource(id, count, count)`.
- **Apple String Catalog**: Typed specifiers (`%@`, `%lld`, `%f`) with `zero`/`one`/`other` variants via `String(localized: "%lld Photos")`.

## 4. Native Formatters & RTL

- Never hand-roll number abbreviations or custom date strings:
  - **Android**: `android.icu.text.CompactDecimalFormat` (`CompactStyle.SHORT`) and `DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)`.
  - **Apple**: `.formatted(.number.notation(.compactName))` / `.formatted(.number)` and `date.formatted(date: .abbreviated, time: .omitted)`.
- **RTL Safety**: Use auto-mirroring icons (`chevron.backward` on Apple, never `chevron.left`; `Icons.AutoMirrored.Filled.ArrowBack` on Android) and `Start`/`End` padding instead of `Left`/`Right`.
