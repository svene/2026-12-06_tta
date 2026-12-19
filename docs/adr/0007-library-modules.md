# Code shared by Technology modules goes into a library module of the project

When several Technology modules of one project need the same code, it goes into a [Library module](../../GLOSSARY.md#structure) of that project, `lib-<technology>`. It is not copied into each module, and it is not moved into a repo of its own. A library module serves inbound and outbound modules alike. It is not a part of the triptych: core, inbound and outbound stay the three parts that give the architecture its name, and a library module supports them. It holds only [Cross slices](../../GLOSSARY.md#structure), never Receivers, SPIs, Handlers or Services. It may depend on `core` and on the Technology's framework, never on a Technology module. The architecture test checks this.

The first case is HTTP. Two inbound HTTP Technologies, the JSON API (`inbound-http-jsonapi`) and the JSON view models (`inbound-http-json-vm`), answer errors with the same [Problem details](../../GLOSSARY.md#http-errors) ([ADR 0003](0003-http-errors-are-problem-details.md), [ADR 0005](0005-form-errors-are-problem-details.md)). `ProblemDetail`, `ProblemType` and `ProblemResponse` were in a module named `inbound-http-problem`. That name made it look like a Technology module, which it is not: it has no Receivers and no Technology of its own. It is now `lib-http`, and later HTTP code that several modules share goes there too. *Superseded for `lib-http` by [ADR 0011](0011-domain-values-generated-from-a-shared-library.md): the three classes are in the Shared library `tta-http`, and projects have no `lib-http` any more. The rules for a Library module stay, for a project's own shared code.*

Until now a TTA project had no shared libraries. The need comes only from the subtypes of one Technology, here the kinds of inbound HTTP. A project with one module per Technology has no use for a library module.

## Considered options

- **Copy the code into each module**: no new module kind, but a Problem type's URI would have two sources that can drift apart.
- **One Technology module depends on the other** (`inbound-http-json-vm` on `inbound-http-jsonapi`): no new module, but it ties two Technologies together, against [ADR 0002](0002-module-per-technology.md).
- **Keep the name `inbound-http-problem`**: no rename for existing projects, but the name claims a direction and a Technology the module does not have, and the next shared HTTP code has no obvious home.
- **A repo of shared libraries**, used by several projects: the code would be shared across projects too, but it adds a release and a version to keep in step. It stays open for when a second project needs the same code. *Taken later by [ADR 0011](0011-domain-values-generated-from-a-shared-library.md), for code that is the same in every project.*
