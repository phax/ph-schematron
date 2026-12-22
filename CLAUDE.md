# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

ph-schematron is a Java library for validating XML documents via ISO Schematron, SchXslt, or a pure-Java implementation. Published to Maven Central under `com.helger.schematron`.

Parent POM: `com.helger:parent-pom:3.2.0` — many plugin defaults (compiler, surefire, javadoc, license, formatter if any) are inherited from there, not declared in this repo.

## Modules

Multi-module Maven build. Order matters (later modules depend on earlier ones), as in the root `pom.xml`:

0. `ph-schematron-bom` — Bill of Materials for all published artifacts (managed with `${project.version}`). It is generated from `EProject` in `../meta` (`MainCreateBOMs`): add a new module to `EProject`, not by hand to the BOM.
1. `ph-schematron-testfiles` — shared test resources (`.sch` / XML samples).
2. `ph-schematron-api` — public API surface: `ISchematronResource`, base classes (incl. the XSLT base classes `AbstractSchematronXSLTBasedResource`, `SchematronXSLTValidator`), SVRL JAXB bindings, the XSLT processor interface `ISchematronXsltProcessor` and its registry, and the general XSLT version `EXsltVersion` (since 11.2.0; its `DEFAULT` 3.0 is the pure XSLT default; `getFromDeclaredVersionOrNull` compares a declared version as decimal number, so `2` is `2.0`. `XsltStylesheetVersionHelper` in `api.xslt` reads the declared version of a stylesheet - root `xsl:stylesheet`/`transform`/`package` or simplified; both checks count an `xsl:package` as at least 3.0, a lower declared version is valid there (W3C suite `declared-modes-*`) - and `checkXsltProcessorSupport` is called by every XSLT creating provider (`isosch`, both `schxslt` packages, `schxslt2`) on the created XSLT just before compiling it; a fixed version per engine is not possible, SchXslt 1 creates 3.0 for the query binding `xslt3`. `EPureXsltVersion` of `pure-xslt` is deprecated for removal: the pure XSLT API takes `EXsltVersion`, with deprecated `EPureXsltVersion` overloads, and `getGeneralXsltVersion ()` next to the deprecated `getXsltVersion ()`, which returns `EXsltVersion` in the next major version). The SVRL JAXB classes are generated from `src/main/resources/external/schemas/svrl.xsd`, which `SVRLMarshaller` also validates against: every element or attribute an engine emits must be in it (SchXslt / SchXslt2 extensions are marked `[ph]`, see `docs/ISSUE-schxslt2-svrl-extensions.md`), and a new element in the SVRL list needs a case in `SVRLVisitor` (it throws on unknown types). `src/main/jaxb/binding.xjb` pins the name of `getActivePatternOrActiveGroupAndFiredRule ()`.
3. `ph-schematron-saxon` — the Saxon XSLT processor (`SaxonXsltProcessor`) and the other Saxon specific parts (transformer factory, DOM bridge, trace listener, s9api processor factory, `SaxonWrappedCollectingTransformErrorListener` that uses the Saxon error code such as `SXWN9001` as error ID of the ph-commons `TransformError`).
4. `ph-schematron-phoxtrot` — the phoxtrot XSLT processor (`PhoxtrotXsltProcessor`, `PhoxtrotTransformerFactories`, telemetry bridge).
5. `ph-schematron-xslt` — engine for prebuilt XSLT files (`SchematronResourceXSLT`). The optional builder setting `xsltVersion (EXsltVersion)` (11.2.0, part of the cache key) is checked in `SchematronProviderXSLTPrebuild` before compiling: the version declared by the stylesheet (read with StAX by `XsltStylesheetVersionHelper` of `api`, root element only) must be lower or equal, and the processor must support it (`ISchematronXsltProcessor.getMaxSupportedXsltVersion`, default and Saxon/phoxtrot: 3.0, XSLT 1.0 in backwards compatible mode - on phoxtrot a default-on claim, `PhoxtrotTransformerFactory.ATTR_BACKWARDS_COMPATIBLE`). The name `xsltVersion` is deliberate: it is the version the stylesheet is written for, i.e. the minimum the processor must support, not a maximum. A failed check is reported to the error listener and leaves the provider invalid. `pure-xslt` checks the version to generate against the processor in `SchematronPureXsltConfig.checkXsltVersionSupported` (also on the uncached path of `SchematronResourcePureXslt`).
6. `ph-schematron-isosch` — ISO Schematron XSLT pipeline (`SchematronResourceSCH`). The 2010 skeleton supports no `xslt3`: an unsupported query binding is rejected with a `TransformerException` after step 2 (`_checkQueryBinding`, the set mirrors the skeleton's templates) that points to SchXslt2 - deliberately no XSLT 3 support here (#210), users should move to `schxslt2`.
7. `ph-schematron-schxslt` — SchXslt 1.x engine, in two bindings of the same SchXslt JAR: package `xslt2` (`SchematronResourceSchXslt_XSLT2`, engine `schxslt`, query binding `xslt2`/`xslt3`) and since 11.1.0 package `xslt1` (`SchematronResourceSchXslt_XSLT1`, engine `schxslt-xslt1`, query binding `xslt` or none; SchXslt itself rejects any other). The two packages are parallel copies - a fix in one usually belongs in the other. The XSLT 1.0 stylesheets declare `schxslt.compile.metadata` untyped, so the `xslt1` provider converts a string value of it to `Boolean` (otherwise `"false"` would be true). Most shared test Schematrons use `xslt2`, so the XSLT 1 samples are in `ph-schematron-testfiles` `external/schxslt-xslt1/` (outside the `test-sch` dir index). `external/schxslt-xslt1/test-sch/` holds physical copies (own dir index, `SchematronTestHelper.getAllValidSchematronXslt1Files ()`) of the 69 shared Schematrons that are XSLT 1.0 compatible, with only `queryBinding` changed to `xslt`; left out are the 5 `example-*` with `fn:current-dateTime()`, `schematron-svrl.sch` (`fn:name`), `xfront/example02-b` (`fn:doc`) and `xfront/example10` (`lt`), and the `error/` files. Compatibility was checked by running the created XSLT on the JDK's XSLTC (a strict XSLT 1.0 processor - Saxon accepts XPath 2 in XSLT 1.0 stylesheets) against Saxon; a change to an original in `test-sch/` must be repeated in its copy, and the "all engines" tests of the engine factory and the CLI use an `xslt` copy of their sample (`levels-xslt1/`, `catalog/doc-xslt1.sch`) for `SCHXSLT1_XSLT1`.
8. `ph-schematron-schxslt2` — SchXslt 2.x engine.
9. `ph-schematron-model` — the Schematron object model (`PSSchema`, reader, writer, preprocessor).
10. `ph-schematron-streamability` — streamability report of a Schematron (`SchematronStreamabilityAnalyzer`: motionless, burst or non-local per rule), on `phoxtrot-xpath` only (burst mode of `XPathStreamabilityAnalyzer`); no engine, no XSLT processor.
11. `ph-schematron-pure-xpath` (artifact `ph-schematron-pure`) — pure-Java engine (no XSLT; XPath-only Schematron, Saxon XPath).
12. `ph-schematron-pure-xslt` — pure-Java SCH → XSLT generator; the generated XSLT is compiled and run through JAXP on the selected XSLT processor (`SchematronProviderXSLTFromPureXslt`, `SchematronXSLTValidator`), with the linear location functions only where `ISchematronXsltProcessor.isAllLocationFunctionsAvailable ()` (Saxon). Since 11.1.0; before on Saxon s9api only. Schema, phase and pattern lets (of the active patterns) are global `xsl:variable`s (since 11.2.2; pattern lets were local variables of every rule template before, evaluated from the rule's node and not visible in rule contexts): ISO/IEC 19757-3 5.4.7 evaluates them from the instance document root, and like the ISO skeleton and SchXslt they are visible in all patterns (XRechnung, EHF rely on it). A name defined twice among them is an `IllegalArgumentException` of `PureXsltStylesheetGenerator.generate` (`PatternLetScopePureXsltTest`). Rule lets stay local variables of the rule template. `SchematronResourcePureXslt.getOrCompileXSLTProvider ()` is public since 11.2.2 (schotspot reads the generated XSLT with it).
13. `ph-schematron-engine-factory` — the logic shared by the Maven plugin, the Ant tasks and the command line client: `SchematronEngineFactory` (resource / XSLT of every `ESchematronEngine` from `SchematronEngineSettings`), `SchematronValidationRunner`, `SchematronXsltCreator`, `SchematronFilePreprocessor`, `SchematronCatalogHelper`; logging goes to a ph-commons `ILogHandler` (each tool adapts its own log; `SchematronToolLogHelper` logs by `IErrorLevel`). No XSLT processor dependency of its own (only `ph-schematron-pure` brings Saxon, `pure-xslt` has no processor dependency since 11.1.0), so its tests select the processor explicitly. Only error and fatal error decide whether a file is valid; a new option belongs here first, then into Maven and Ant (keep them aligned). `SchematronEngineSettings.xsltVersion` (11.2.0, parsed from text by `SchematronEngineFactory.getXsltVersion`) is the generated version for `pure-xslt` and the version check for `xslt`, ignored by the other engines.
14. `ph-schematron-validator` — XML Schema and RELAX NG validation of Schematron files (Jing/Trang); no Schematron engine.
15. `ph-schematron-cli` — command line client (picocli; `SchematronCli` with the commands `validate`, `convert`, `preprocess`, `streamability`, `check`) on top of `ph-schematron-engine-factory`. Shaded JAR `ph-schematron-cli-<version>-shaded.jar` (same name locally in `target/` and deployed) with both XSLT processors; Saxon unless `--xslt-processor` is given. Exit codes 0 ok, 1 expectation not met, 2 usage, 3 invalid Schematron / technical error. Tests run it in-process via `CliRunner`. `Dockerfile` (Temurin 25 JRE, `WORKDIR /data`) downloads the shaded JAR of the build argument `VERSION` (required) from the GitHub release - never from `target/`, so that no local files end up in the image; The image build has a training run for the JDK 25 AOT cache (`-XX:AOTCacheOutput`, used via `-XX:AOTCache` in the `ENTRYPOINT`; its JVM options must stay identical to those of the `ENTRYPOINT`), with `ph-schematron-cli/src/test/resources/external/levels/levels.sch` and `valid.xml` downloaded from the release tag on GitHub - moving or renaming them breaks the image build. image `phelger/schematron`, built and pushed manually with `docker/build-all.sh [version]` (the default version is a constant in the script - bump it on release; `docker buildx`, amd64 + arm64 in one image), no CI.
16. `ph-schematron-maven-plugin` — Maven plugin (`packaging = maven-plugin`).
17. `ph-schematron-ant-task` — Ant task.
18. `ph-schematron-benchmarks` — JMH benchmarks (not deployed). `BenchmarkSaxonVsPhoxtrot` compares both processors for every XSLT pipeline; `MainRunBenchmarks` runs benchmarks from the IDE (JMH command line as arguments) and logs a Saxon / phoxtrot table. It needs `META-INF/BenchmarkList` from the JMH annotation processor, i.e. a Maven compile of the module.
19. `ph-schematron-it` — integration tests (all engines on both XSLT processors, telemetry) and the phoxtrot vs. Saxon comparison tests (`CreatedXSLTPhoxtrotVsSaxonComparisonTest`, `SVRLPhoxtrotVsSaxonComparisonTest`). Both processors are on its class path, so its tests always select the processor explicitly.

Version 11 (on `master`) separates the pipeline (`ESchematronEngine`) from the XSLT processor (Saxon or phoxtrot);
the plan with all decisions is `docs/PLAN-phoxtrot-engine.md`. The JAXP pipeline modules (`isosch`, `xslt`, `schxslt`,
`schxslt2`, and since 11.1.0 `pure-xslt`) have no processor dependency. Their tests run twice (two surefire executions): once with only
`ph-schematron-saxon`, once with only `ph-schematron-phoxtrot` on the class path (`classpathDependencyExcludes`);
reports of the second run are in `target/surefire-reports-phoxtrot`. With exactly one processor on the class path it
is used automatically, otherwise it must be set via `xsltProcessor (...)`. Saxon is the reference: every difference
of phoxtrot is filed in `../phoxtrot/docs/SUGGESTIONS.md`, and a test may only exclude or normalise it with a comment
naming the suggestion. Do not change anything else in the phoxtrot repository (another session works there).

Input trees: a DOM document to validate goes to the processor's own tree, never as a navigated DOM: a document of the
caller via `SchematronXSLTValidator.createSourceForNode`, an internally parsed one via
`ISchematronXsltProcessor.createSourceForInternalDocument` (Saxon: `SaxonDOMSource`, converted in `getEffectiveSource`;
phoxtrot: `XdmSource`). Only a plain `DOMSource` passed to the `Source` methods (#198), a node other than a document,
and the pure XPath engine with a custom validation handler without `copyDomToSaxonTree` keep the DOM.
`SchematronResourceXSLTProcessorTreeTest` and `SchematronResourcePureXsltProcessorTreeTest` check this on both processors.

Static base URI (#208): every provider that creates an XSLT (`isosch`, both `schxslt` packages, `schxslt2`, `pure-xslt`)
compiles it as `DOMSource` with the system ID `SchematronXSLTBaseURL.findSystemID` (URL of the Schematron, `null` for
in-memory resources). Without it, a relative `document()` fails on phoxtrot (XTDE1162) and works on Saxon only through
its URI resolver fallback. `SchematronAllEnginesDocumentRelativeTest` (it, sample `external/document-relative/` of
`testfiles`) checks it on both processors.

Current date and time (since 11.1.0, phive#44): the XSLT based resources and `SchematronResourcePureXslt` take an
optional `java.time.Clock` (builder `clock`). `SchematronXSLTValidator` reads it once per validation and applies it to
the new transformer via `ISchematronXsltProcessor.setCurrentDateTime` (Saxon allows it only once per controller); its
offset is the implicit time zone. It is an execution setting: never part of a `*Config` or a cache key. The pure XPath
engine has no clock. `SchematronAllEnginesCurrentDateTimeTest` (it) checks it on both processors.

Public API entry points users see first: `SchematronResourceSCH`, `SchematronResourceXSLT`, `SchematronResourcePure`, `SchematronResourceSchXslt`.

## Build & Test

- Full build: `mvn --batch-mode --update-snapshots install`
- Single module: `mvn -pl ph-schematron-pure-xpath -am install`
- Single test: `mvn -pl ph-schematron-pure-xpath -Dtest=SchematronResourcePureXPathTest test`
- Snapshot deploy (CI only, JDK 21): `mvn -P release-snapshot deploy`

Java 21 is the baseline from version 11 on (`java.version` in the root `pom.xml`; phoxtrot requires 21). Build with JDK 21 or later.
CI runs the matrix on JDK 21 and 25 (`.github/workflows/maven.yml`). Anything that compiles on 21 must still compile on 25 — avoid removed/preview APIs.

phoxtrot (`com.helger.phoxtrot`, version in the `phoxtrot.version` property) is a sibling project at `../phoxtrot`; while it is a SNAPSHOT that is not deployed, it must be installed locally (`mvn install` there) before this build.

## Tests

- JUnit **4** (`org.junit.Test`, `org.junit.Assert.*`). Do not introduce JUnit 5 here unless converting the whole module.
- One test class per public class, suffix `Test` (e.g. `SchematronResourcePureXPathTest`). No `FuncTest`/`IT` split.
- Shared test schematrons / XML live in `ph-schematron-testfiles` — reuse them rather than inlining samples.

## Style

Follow the rules already in `~/.claude/rules/naming.md` and `~/.claude/rules/behaviour.md` — they describe this codebase's conventions accurately. Quick reminders specific to this repo:

- Hungarian notation is used throughout (`m_sPhase`, `m_aErrorHandler`, `aResource`, `sPhase`). New fields/params must match.
- Nullness annotations come from `org.jspecify.annotations` (`@NonNull`, `@Nullable`), not JSR-305. `@Nonempty` comes from `com.helger.annotation`.
- Logger pattern: `private static final Logger LOGGER = LoggerFactory.getLogger (ClassName.class);` — use inline string concatenation in log calls, not SLF4J `{}` placeholders.
- License header: Apache 2.0, copyright "Philip Helger" — template at `src/etc/license-template.txt`. Year range currently `2014-2026`.
- No formatter plugin is declared in this repo. Match surrounding files exactly (spacing before parens, before generics' angle brackets).

## Git

- **Never** run `git push` — the user always pushes. A PreToolUse hook in `.claude/settings.json` blocks it deterministically.
- `git commit` only when the user has given permission for the task at hand; otherwise stage with `git add <specific paths>` and stop. Commit messages carry no assistant attribution.
- Read-only git commands (`status`, `diff`, `log`, `show`, `branch`) are fine.

## Wiki

User-facing docs live in a separate repo: `https://github.com/phax/ph-schematron/wiki` (clone is typically a sibling directory if present). Don't write user docs into this repo's README.
