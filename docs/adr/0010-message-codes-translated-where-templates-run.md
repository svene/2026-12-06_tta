# Message codes, translated where the templates run

Each violation in the [Problem details](../../GLOSSARY.md#http-errors) of invalid input carries a [Message code](../../GLOSSARY.md#messages) with its parameters, next to its `detail` and `pointer`. The text a user reads comes from the [Message catalog](../../GLOSSARY.md#messages) of the language the app is shown in, and it is made **where the templates run**: in the browser with htmx + Hono, on the [Front server](../../GLOSSARY.md#ui) with Hono in front. The system's server never translates. The browser's own form checks use the same codes: the form's View model carries a code and parameters for each validity state of a field, so a constraint reads the same, word for word, whether the browser or the server found the violation. This is a rule of the [validation Technique](../techniques/validation/README.md#message-codes), not just a default of the Scaffolder. The mechanism (catalogs, choice of language, who adds the text) is the [i18n Technique](../techniques/i18n/README.md).

The code of a constraint is the validation library's own message key, with Bean Validation `jakarta.validation.constraints.Positive.message`, and the parameters are the constraint's attributes. So the catalogs can be generated from the translations the library brings (`ValidationMessages_<lang>.properties`), with no table that maps one set of names to another. The code of a [Business rule](../../GLOSSARY.md#validation) is its [Problem type](../../GLOSSARY.md#http-errors). Codes and parameters are extension members, which RFC 9457 allows. `detail`, `title` and every log line, Kafka's included, stay English: `detail` is the JSON API's message and the fallback for a code the catalog does not know.

This adds to the violations of [ADR 0003](0003-http-errors-are-problem-details.md) and [ADR 0005](0005-form-errors-are-problem-details.md), and it settles what ADR 0005 left open: the browser's messages were in the browser's language, the server's in Bean Validation's.

What it costs: a code is published with the API, so it can no more change than a Problem type's URI, and the codes are the validation library's names. The View model carries more per field. Every UI needs a catalog, even with one language.

## Considered options

- **Keep two languages** (the browser words its checks in its language, the server in English): nothing to build, but wrong for every user whose language is not English, and one constraint has two wordings.
- **Localise on the server, by `Accept-Language`**: the usual way, but the header ignores the language the user chose in the app, the locale has to be threaded into the static `ConstructorValidation`, and a form's View model is needed per locale instead of once per record.
- **The server's text replaces the browser's** (sent with the Field constraints): one language and one wording, but the server's language, not the user's.
- **The mechanism inside the validation Technique**: fewer pages, but catalogs and the choice of language serve the templates' own texts too; nothing about them is specific to validation.
- **Always translate in the browser** (the first version of this decision): one place, but with Hono in front the templates run on the Front server, so both places would need the catalog and the browser's bundle would grow.
