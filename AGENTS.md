## Oraxen Plugin
Oraxen is a Paper/Folia plugin for versions 1.20.1 through 26.3 that allows administrators to add custom content to their servers through YAML configuration and simple file setup.

### Rules
- All changes must be compatible with Folia.
- Prefer the modern Paper API over older Bukkit APIs.
- Variables should be lowercase or camelCase.
- When logging an exception, log the descriptive message on its own line with the normal prefix. Log the exception on the next line without a prefix.
- NMS handler code lives once in `nms/shared` and each NMS module copies it into its own package at build time. Put calls that differ between the 1.21.11 and 26.x dev bundles in the `NmsAccessors` class of both `nms/java21` and `nms/java25`.

### Testing

#### When to write tests
- Default to not adding tests. Add a test only for non-trivial, self-contained logic where a real bug could silently return, such as config migrations, YAML or JSON parsers, pack merging, text transformations, or real NMS codec conversions.
- Skip unit tests for Bukkit or Paper listeners, commands, gameplay wiring, Folia scheduling, thin glue code, behavior-preserving refactors, and trivial fixes. Verify those changes on a real server instead of faking the server with mocks.
- Do not add a test just because a pull request has no tests. A clean change with zero new tests is better than a bloated pull request with mocked tests.

#### How to write tests
- Test real behavior on real inputs and assert real outputs. Do not assert internal call sequences with `verify`, `inOrder`, or argument captors.
- Do not use `mockStatic`, `CALLS_REAL_METHODS`, `doAnswer` stubs that re-implement production logic, or reflection into `OraxenPlugin`, `JavaPlugin`, or Bukkit internals. If code cannot be tested without those, do not unit test it, or extract the pure logic into a small helper and test only that helper.
- Do not mock Bukkit, Paper, or NMS objects like `ItemStack`, `ItemMeta`, `Block`, `Player`, `Location`, or `NMSHandler`.
- Keep tests short and focused. One or two concise tests covering the actual regression or edge case beat a matrix of redundant cases. Extend an existing test file when one fits instead of creating a new file.
- If the test setup is longer than the production logic under test, delete the test.
