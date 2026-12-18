# Bean Validation messages: which use EL, and each constraint's parameters

Answers [#71](https://github.com/svene/2026-12-06_tta/issues/71), part of map [#62](https://github.com/svene/2026-12-06_tta/issues/62). The question: which messages in Hibernate Validator's bundled `ValidationMessages_<lang>.properties` use EL (`${...}`) and which only plain parameters (`{value}`), what each built-in constraint's message refers to, and which languages ship.

## Version and how it was derived

| Step | Source | Result |
|---|---|---|
| Scaffolder's Quarkus platform version | `src/main/resources/templates/bare/pom.xml.mustache` line 21 in `svene/2026-11-29_tta-scaffolder` (`<quarkus.platform.version>`) | `3.40.2.1` |
| Hibernate Validator version the Quarkus BOM manages | `io/quarkus/platform/quarkus-bom/3.40.2.1/quarkus-bom-3.40.2.1.pom`, `org.hibernate.validator:hibernate-validator` in `dependencyManagement` | **9.1.5.Final** |
| Jakarta Validation API version the same BOM manages | same pom, `jakarta.validation:jakarta.validation-api` | 3.1.1 |
| Expression Language implementation | `quarkus-hibernate-validator-3.40.2.1.pom` depends on `org.glassfish.expressly:expressly` | Expressly (Jakarta EL) |

Every fact below comes from the `hibernate-validator-9.1.5.Final` jar and its `-sources.jar` (the `org/hibernate/validator/ValidationMessages*.properties` files, the constraint annotations, the interpolator classes), from `jakarta.validation-api-3.1.1-sources.jar`, from the `quarkus-hibernate-validator-3.40.2.1.jar` config model, and from the Jakarta Validation 3.1 specification. Each artifact was read from a Maven Central copy in the local Maven repository and unpacked into its own empty directory; no code from it was run.

## How a message is interpolated

Message interpolation in the Jakarta Validation 3.1 specification, section 6.3 (read at <https://jakarta.ee/specifications/bean-validation/3.1/jakarta-validation-spec-3.1>; the text below is a condensed reading of sections 6.3.1 to 6.3.1.3, not a verbatim quote):

1. A message may contain **message parameters** `{name}` and **message expressions** `${expression}`.
2. Algorithm (6.3.1.1): look the `{...}` terms up as keys in the application's `ValidationMessages` bundle, recursively; then in the provider's built-in bundle, not recursively; repeat while the built-in bundle replaced anything; then replace the remaining `{name}` whose name is a constraint **attribute** with the attribute's value; **then** evaluate each `${...}` with Jakarta Expression Language. "Parameter interpolation takes precedence over expressions": by the time EL runs, every `{value}` in the message is already text.
3. The EL context (6.3.1.3) holds each constraint attribute under its attribute name, the validated value as `validatedValue`, and a bean `formatter` with `format(String, Object...)` that behaves like `java.util.Formatter` for the resolved locale, for example `${formatter.format('%1$.2f', validatedValue)}`. An expression that fails is left unchanged in the message.
4. Escapes (6.3.1): `\{`, `\}`, `\\`, `\$`.

Hibernate Validator 9.1.5.Final implements this in `AbstractMessageInterpolator.interpolateMessage` (resolve bundles, then parameters, then EL, then unescape) and `ElTermResolver`:

- `{name}` is resolved by `ParameterTermResolver`: first from message parameters added by the validator through `HibernateConstraintValidatorContext.addMessageParameter`, then from the constraint's attributes (`getConstraintDescriptor().getAttributes()`). An unknown name stays as typed. Array values render with `Arrays.toString` (`InterpolationHelper.resolveToString`), other values with `toString()`.
- `${...}` is resolved by `ElTermResolver`, which binds `validatedValue`, `formatter` (`FormatterWrapper`, per locale), every annotation attribute by its name, and any expression variables the validator added.
- The Duration messages join strings with `+=`, the string concatenation operator of Jakarta EL, for example `' ' += days += ' days'`.

### Which EL features the built-in messages need

Every EL expression in the bundled messages uses only variables (attributes, `validatedValue`), the conditional `?:`, comparison and arithmetic operators, and `+=`. None calls a method and none reads a bean property. That is the `variables` level of `ExpressionLanguageFeatureLevel`:

| Level | What it allows (`ExpressionLanguageFeatureLevel` javadoc) | Built-in messages evaluated? |
|---|---|---|
| `none` | EL not interpolated; `AbstractMessageInterpolator` skips the EL step | No. The text `${inclusive == true ? 'or equal to ' : ''}` stays literally in the message. `{value}` parameters still resolve. |
| `variables` | Variables added via `addExpressionVariable`, the `formatter`, the `ResourceBundle`s (and, per `ElTermResolver`, the attributes and `validatedValue`) | Yes |
| `bean-properties` | `variables` plus bean property access; the minimum for a specification-compliant implementation | Yes |
| `bean-methods` | plus method calls; can lead to code execution if user input reaches an expression | Yes (more than needed) |

For static `message` attributes of constraint annotations, `default` means `bean-properties`; for custom violations built in code it means `none`, and `variables` once EL is enabled for that violation (`ExpressionLanguageFeatureLevel.interpretDefaultForConstraints` / `interpretDefaultForCustomViolations`).

`ParameterMessageInterpolator` (a Hibernate Validator class for environments without EL) does not evaluate EL at all: for a `${...}` term it logs a warning and returns the term unchanged (`warnElIsUnsupported`). `{value}` terms still resolve. With it, `@DecimalMin`, `@DecimalMax`, `@LuhnCheck`, `@Mod10Check`, `@Mod11Check`, `@DurationMin` and `@DurationMax` show their `${...}` source text.

### Quarkus

The Quarkus extension `quarkus-hibernate-validator` 3.40.2.1 exposes the level as `quarkus.hibernate-validator.expression-language.constraint-expression-feature-level`, a build-time property of type `ExpressionLanguageFeatureLevel`, default `bean-properties` (from `META-INF/quarkus-config-doc/quarkus-config-model.json` in the extension jar). Its description says it affects only "static" messages set through `message` on constraint annotations, not custom violations created in validator code. The default therefore evaluates all bundled messages. I did not check which message interpolator class Quarkus instantiates at runtime; the recorder takes an injectable `jakarta.validation.MessageInterpolator` and `LocalesBuildTimeConfig` (class signatures), so the locales Quarkus offers are limited by `quarkus.locales` / `quarkus.default-locale`, which this research did not read further.

## Result in one view

In the root bundle (`ValidationMessages.properties`, 57 keys), **7 messages use EL** and the rest use only plain parameters or no parameter:

| EL users | What the EL does |
|---|---|
| `DecimalMin`, `DecimalMax` | one conditional: adds "or equal to " when `inclusive` is true |
| `DurationMin`, `DurationMax` | conditionals per time unit: singular or plural wording, omit zero units, " 0" when everything is zero, plus the inclusive conditional |
| `LuhnCheck`, `Mod10Check`, `Mod11Check` | print `validatedValue` (no conditional, no formatting) |

Messages that use only `{name}` parameters: `Digits`, `Max`, `Min`, `Pattern`, `Size`, `Currency`, `EAN`, `Length`, `CodePointLength`, `ParametersScriptAssert`, `Range`, `ScriptAssert`. All other messages are constant text. Nothing in the bundled English text calls `formatter`.

## Per-constraint tables

The "Attributes" column lists the annotation's own attributes besides `message`, `groups` and `payload`, with defaults (from the 9.1.5.Final / API 3.1.1 sources). "EL" says what the expression does. The message keys are the keys in `ValidationMessages.properties`, which is also the key each annotation's `message()` default points to (checked on every annotation in the sources), with the exception noted for `BitcoinAddress`.

### Jakarta Bean Validation constraints (`jakarta.validation.constraints.<Name>.message`)

| Constraint | Message (root bundle) | Parameters used | Come from attribute | EL used and what it does |
|---|---|---|---|---|
| `AssertFalse` | must be false | none | none | none |
| `AssertTrue` | must be true | none | none | none |
| `DecimalMax` | must be less than ${inclusive == true ? 'or equal to ' : ''}{value} | `{value}` | `String value` | `${inclusive == true ? 'or equal to ' : ''}`: reads attribute `inclusive` (default true); conditional that inserts "or equal to " |
| `DecimalMin` | must be greater than ${inclusive == true ? 'or equal to ' : ''}{value} | `{value}` | `String value` | same as `DecimalMax` |
| `Digits` | numeric value out of bounds (<{integer} digits>.<{fraction} digits> expected) | `{integer}`, `{fraction}` | `int integer`, `int fraction` | none |
| `Email` | must be a well-formed email address | none | (`String regexp = ".*"`, `Flag[] flags` exist but are not in the message) | none |
| `Future` | must be a future date | none | none | none |
| `FutureOrPresent` | must be a date in the present or in the future | none | none | none |
| `Max` | must be less than or equal to {value} | `{value}` | `long value` | none (English); the Azerbaijani bundle uses EL, see below |
| `Min` | must be greater than or equal to {value} | `{value}` | `long value` | none (English); Azerbaijani uses EL |
| `Negative` | must be less than 0 | none | none | none |
| `NegativeOrZero` | must be less than or equal to 0 | none | none | none |
| `NotBlank` | must not be blank | none | none | none |
| `NotEmpty` | must not be empty | none | none | none |
| `NotNull` | must not be null | none | none | none |
| `Null` | must be null | none | none | none |
| `Past` | must be a past date | none | none | none |
| `PastOrPresent` | must be a date in the past or in the present | none | none | none |
| `Pattern` | must match "{regexp}" | `{regexp}` | `String regexp` (and `Flag[] flags`, not in the message). `PatternValidator` also registers a message parameter `regexp` with the regexp escaped by `InterpolationHelper.escapeMessageParameter` and `MessageParameterEscaping.NONE`, so the text of the expression is shown literally even if it contains `{`, `}`, `$` or `\` | none |
| `Positive` | must be greater than 0 | none | none | none |
| `PositiveOrZero` | must be greater than or equal to 0 | none | none | none |
| `Size` | size must be between {min} and {max} | `{min}`, `{max}` | `int min = 0`, `int max = Integer.MAX_VALUE` | none |

### Hibernate Validator constraints (`org.hibernate.validator.constraints.<Name>.message`)

| Constraint | Message (root bundle) | Parameters used | Come from attribute | EL used and what it does |
|---|---|---|---|---|
| `CreditCardNumber` | invalid credit card number | none | `boolean ignoreNonDigitCharacters = false` (not in message) | none |
| `Currency` | invalid currency (must be one of {value}) | `{value}` | `String[] value`; array rendered with `Arrays.toString`, for example `[EUR, USD]` | none |
| `EAN` | invalid {type} barcode | `{type}` | `Type type = EAN13`, an enum rendered with `toString()` | none |
| `IpAddress` | invalid IP address | none | `Type type = ANY` (not in message) | none |
| `ISBN` | invalid ISBN | none | `Type type = ISBN_13` (not in message) | none |
| `Length` | length must be between {min} and {max} | `{min}`, `{max}` | `int min = 0`, `int max = Integer.MAX_VALUE` | none |
| `CodePointLength` | length must be between {min} and {max} | `{min}`, `{max}` | `int min = 0`, `int max = Integer.MAX_VALUE` (also `normalizationStrategy`, not in message) | none |
| `LuhnCheck` | the check digit for ${validatedValue} is invalid, Luhn Modulo 10 checksum failed | none as `{}` | none (uses the EL variable `validatedValue`; attributes `startIndex`, `endIndex`, `checkDigitIndex`, `ignoreNonDigitCharacters` are not in the message) | `${validatedValue}`: prints the validated value as text |
| `Mod10Check` | the check digit for ${validatedValue} is invalid, Modulo 10 checksum failed | none as `{}` | none; attributes `multiplier = 3`, `weight = 1`, `startIndex`, `endIndex`, `checkDigitIndex`, `ignoreNonDigitCharacters` unused | `${validatedValue}`: prints the validated value |
| `Mod11Check` | the check digit for ${validatedValue} is invalid, Modulo 11 checksum failed | none as `{}` | none; attributes `threshold`, `startIndex`, `endIndex`, `checkDigitIndex`, `ignoreNonDigitCharacters`, `treatCheck10As`, `treatCheck11As`, `processingDirection` unused | `${validatedValue}`: prints the validated value |
| `Normalized` | must be normalized | none | `Normalizer.Form form = NFC` (not in message) | none |
| `ParameterScriptAssert` | script expression "{script}" didn't evaluate to true | `{script}` | not an attribute: `ParameterScriptAssertValidator` adds a message parameter `script` with the escaped script text (attributes are `lang`, `script`). Note the message key is spelled `ParametersScriptAssert` (plural) while the annotation is `ParameterScriptAssert` | none |
| `Range` | must be between {min} and {max} | `{min}`, `{max}` | `long min = 0`, `long max = Long.MAX_VALUE` | none |
| `ScriptAssert` | script expression "{script}" didn't evaluate to true | `{script}` | message parameter `script` added by `ScriptAssertValidator` (escaped script text); attributes `lang`, `script`, `alias = "_this"`, `reportOn` | none |
| `UniqueElements` | must only contain unique elements | none in the bundled text | none; `UniqueElementsValidator` adds a message parameter `duplicates` (the duplicates joined with ", ") that a custom message can use | none |
| `URL` | must be a valid URL | none | `protocol`, `host`, `port`, `regexp`, `flags` (not in message) | none |
| `UUID` | must be a valid UUID | none | `allowEmpty`, `allowNil`, `version`, `variant`, `letterCase` (not in message) | none |
| `br.CNPJ` | invalid Brazilian corporate taxpayer registry number (CNPJ) | none | none | none |
| `br.CPF` | invalid Brazilian individual taxpayer registry number (CPF) | none | none | none |
| `br.TituloEleitoral` | invalid Brazilian Voter ID card number | none | none | none |
| `kor.KorRRN` | invalid Korean resident registration number (KorRRN) | none | none | none |
| `pl.REGON` | invalid Polish Taxpayer Identification Number (REGON) | none | none | none |
| `pl.NIP` | invalid VAT Identification Number (NIP) | none | none | none |
| `pl.PESEL` | invalid Polish National Identification Number (PESEL) | none | none | none |
| `ru.INN` | invalid Russian taxpayer identification number (INN) | none | none | none |
| `time.DurationMax` | must be shorter than${...}... (see below) | none as `{}` | attributes `long days, hours, minutes, seconds, millis, nanos` (all default 0) and `boolean inclusive = true` | one `${...}` per part, each reading the attribute of the same name; see below |
| `time.DurationMin` | must be longer than${...}... (see below) | none as `{}` | same attributes as `DurationMax` | same as `DurationMax` |
| `BitcoinAddress` | (see below) | built from other keys | `BitcoinAddressType[] value = ANY` | none |

#### `DurationMax` and `DurationMin` expressions

The root text of `DurationMax`, split into its seven `${...}` terms:

```
must be shorter than
${inclusive == true ? ' or equal to' : ''}
${days == 0 ? '' : days == 1 ? ' 1 day' : ' ' += days += ' days'}
${hours == 0 ? '' : hours == 1 ? ' 1 hour' : ' ' += hours += ' hours'}
${minutes == 0 ? '' : minutes == 1 ? ' 1 minute' : ' ' += minutes += ' minutes'}
${seconds == 0 ? '' : seconds == 1 ? ' 1 second' : ' ' += seconds += ' seconds'}
${millis == 0 ? '' : millis == 1 ? ' 1 milli' : ' ' += millis += ' millis'}
${nanos == 0 ? '' : nanos == 1 ? ' 1 nano' : ' ' += nanos += ' nanos'}
${days == 0 && hours == 0 && minutes == 0 && seconds == 0 && millis == 0 && nanos == 0 ? ' 0' : ''}
```

(joined without separators in the file, one line). `DurationMin` is the same with "must be longer than". What the EL does: the inclusive conditional; per unit a three-way conditional (omit when zero, singular when one, otherwise number plus plural, built with `+=`); a last conditional adds " 0" when all units are zero. Example for `days = 1, hours = 2` and `inclusive = true`: "must be shorter than or equal to 1 day 2 hours". No `formatter` call, no number formatting.

#### `BitcoinAddress`

The annotation's `message()` default is `{org.hibernate.validator.constraints.BitcoinAddress.message}`, a key that is **not** in the bundle. `BitcoinAddressValidator` disables the default violation and builds its own template: `{...BitcoinAddress.message.single} {...BitcoinAddress.type.<type>}` for one type, or `{...message.multiple} {type.a}, {type.b}` for several. These resolve as bundle keys (step 1 of the algorithm), not as attributes. Root texts: `message.single` = "must be a valid Bitcoin address for the type:", `message.multiple` = "must be a valid Bitcoin address for one of these types:", `type.p2pkh` = "Legacy (P2PKH)", `type.p2sh` = "Nested SegWit (P2SH)", `type.bech32` = "Native SegWit (Bech32)", `type.p2wsh` = "SegWit variant of P2SH (P2WSH)", `type.p2wpkh` = "SegWit variant of P2PKH (P2WPKH)", `type.p2tr` = "Taproot (P2TR)". No EL.

## Languages that ship

Resource bundle files `org/hibernate/validator/ValidationMessages*.properties` in 9.1.5.Final, 28 files:

| Bundle | Keys | EL messages in it |
|---|---|---|
| root (English) | 57 | 7 |
| `_en` | 0 (comment only: empty on purpose, so lookups for `en` fall to the root bundle instead of the JVM default locale) | 0 |
| `_ar` Arabic | 24 | 2 (`DecimalMin`, `DecimalMax`) |
| `_az` Azerbaijani | 56 | 9 |
| `_cs` Czech | 46 | 7 |
| `_da` Danish | 46 | 7 |
| `_de` German | 46 | 7 |
| `_es` Spanish | 46 | 7 |
| `_fa` Persian | 36 | 7 |
| `_fr` French | 46 | 7 |
| `_hu` Hungarian | 46 | 7 |
| `_it` Italian | 47 | 7 |
| `_ja` Japanese | 44 | 7 |
| `_ko` Korean | 44 | 7 |
| `_mn_MN` Mongolian | 19 | 0 |
| `_nl` Dutch | 39 | 7 |
| `_pl` Polish | 56 | 7 |
| `_pt` Portuguese | 51 | 7 |
| `_pt_BR` Portuguese (Brazil) | 4 | 0 |
| `_pt_PT` Portuguese (Portugal) | 8 | 0 |
| `_ro` Romanian | 46 | 7 |
| `_ru` Russian | 46 | 7 |
| `_sk` Slovak | 27 | 5 |
| `_tr` Turkish | 19 | 0 |
| `_uk` Ukrainian | 56 | 7 |
| `_zh` Chinese | 44 | 7 |
| `_zh_CN` Chinese (China) | 36 | 7 |
| `_zh_TW` Chinese (Taiwan) | 44 | 7 |

So 26 languages and variants besides English, plus the empty `_en`. Observations:

- Which keys use EL in the translations: the same seven as in English (`DecimalMin`, `DecimalMax`, `DurationMin`, `DurationMax`, `LuhnCheck`, `Mod10Check`, `Mod11Check`) in most bundles. Exceptions: `_ar` translates only `DecimalMin` and `DecimalMax`; `_sk` lacks `DurationMin` and `DurationMax`; `_mn_MN`, `_tr`, `_pt_BR`, `_pt_PT` use none.
- **`_az` also uses EL in `Min` and `Max`**: `{value}-${value != 0 && value % 1000000 != 0 && value % 1000000000 != 0 && (value % 100 == 0 || ... || value % 10 == 8) ? 'dən' : 'dan'} ...`. It computes the Azerbaijani suffix ("-dən" / "-dan") from the number's last digits, with the arithmetic operator `%` on the attribute `value`. This is the only place EL does grammar (suffix choice) instead of an optional phrase. It works in EL because `{value}` is replaced first by text, while the EL variable `value` is still the `long` attribute.
- Translations are not complete: a key missing from a bundle falls back to the parent bundle (for example `_pt_BR` to `_pt` to root), per the specification's bundle lookup and standard `ResourceBundle` parent chains; this fallback was not tested.
- Locale selection is not checked here; `AbstractMessageInterpolator` takes a `LocaleResolver` (default `DefaultLocaleResolver`), and Quarkus restricts the supported locales through its locale configuration.

## What this means for a Message catalog in the browser (for map #62)

- A Message code for a constraint is its message key (`jakarta.validation.constraints.Size.message`), as in the glossary. Its parameters are the attributes in the tables, plus the validator-added ones (`regexp` as escaped text for `Pattern`, `script` for the script constraints, `duplicates` for `UniqueElements`).
- A browser-side catalog can interpolate the plain `{name}` parameters with a simple replacement. Only seven keys (and `Min`/`Max` in `_az`) need more: `DecimalMin`/`DecimalMax` need the boolean `inclusive` and a conditional; `DurationMin`/`DurationMax` need the six numeric attributes and `inclusive` and the singular/plural/zero logic; `LuhnCheck`/`Mod10Check`/`Mod11Check` need the validated value, which the server must then send as a parameter (it is not an attribute).
- Whether a Message code sent over the wire carries the raw attributes (so the browser decides the wording) or the already interpolated server text is a decision for the map; this file only fixes the facts about what the attributes are.

## Sources

- Hibernate Validator 9.1.5.Final: `hibernate-validator-9.1.5.Final.jar` and `-sources.jar` (Maven Central), files `org/hibernate/validator/ValidationMessages*.properties`, `org/hibernate/validator/constraints/**` (annotations), `org/hibernate/validator/messageinterpolation/{AbstractMessageInterpolator,ParameterMessageInterpolator,ExpressionLanguageFeatureLevel}.java`, `org/hibernate/validator/internal/engine/messageinterpolation/{ElTermResolver,ParameterTermResolver,util/InterpolationHelper}.java`, `org/hibernate/validator/internal/constraintvalidators/{bv/PatternValidator,hv/BitcoinAddressValidator,hv/UniqueElementsValidator,hv/ScriptAssertValidator,hv/ParameterScriptAssertValidator}.java`.
- Jakarta Validation API 3.1.1: `jakarta.validation-api-3.1.1-sources.jar` (constraint annotations, `MessageInterpolator`).
- Jakarta Validation 3.1 specification, section 6.3 "Message interpolation": <https://jakarta.ee/specifications/bean-validation/3.1/jakarta-validation-spec-3.1>.
- Quarkus platform BOM 3.40.2.1 (`quarkus-bom-3.40.2.1.pom`) and `quarkus-hibernate-validator-3.40.2.1` (pom, `META-INF/quarkus-config-doc/quarkus-config-model.json`).
- Scaffolder: `svene/2026-11-29_tta-scaffolder`, `src/main/resources/templates/bare/pom.xml.mustache` (Quarkus platform version).
- Not read: the Hibernate Validator reference guide (the interpolator javadoc and source were used instead, being the primary source for behaviour); Quarkus's runtime choice of `MessageInterpolator`.
