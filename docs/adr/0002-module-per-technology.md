# One module per direction and technology, not per feature

We cut modules by direction and technology (`inbound-kafka`, `outbound-httpclient`, …) around one `core` module, not by feature or domain concept. With this cut the module graph enforces the architecture at compile time: the core cannot see adapters, and adapters cannot see each other. The module count also grows with the number of technologies, not with the number of features. Each technology's configuration lives in one place, and upgrading a library touches one module. The price: modules do not separate features from each other, so feature-slice independence needs an architecture test (ArchUnit) instead of the compiler.

## Considered options

- **Module per feature or domain concept**: intuitive at first, but the module count explodes, every module repeats the same technology setup, and nothing stops a feature module from reaching into an adapter.
- **Module per feature × technology**: enforces both kinds of boundary, but multiplies the modules.
