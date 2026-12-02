# ph-schematron-benchmarks

[JMH](https://github.com/openjdk/jmh) micro-benchmarks comparing the different
ph-schematron validation engines against each other. This module is **not**
deployed to Maven Central &ndash; it only exists to profile the implementations.

## Building

```
mvn -pl ph-schematron-benchmarks -am -DskipTests package
```

This produces a self-contained runnable JAR at
`ph-schematron-benchmarks/target/benchmarks.jar`.

## Running

Run all benchmarks:

```
java -jar ph-schematron-benchmarks/target/benchmarks.jar
```

Run a subset by regular expression (matched against the fully qualified
method name), e.g. only the cross-engine validity comparison:

```
java -jar ph-schematron-benchmarks/target/benchmarks.jar BenchmarkSchematronValidity
```

The engines log verbosely via `slf4j-simple`; raise the level to keep the JMH
output readable:

```
java -Dorg.slf4j.simpleLogger.defaultLogLevel=warn -jar ph-schematron-benchmarks/target/benchmarks.jar ...
```

### From the IDE

Run `com.helger.schematron.benchmark.MainRunBenchmarks` as a Java application.
Without arguments it runs `BenchmarkSaxonVsPhoxtrot`; otherwise the arguments
are the usual JMH command line, e.g.

```
BenchmarkManyFailures
BenchmarkSaxonVsPhoxtrot -p engine=schxslt-xslt1 -p scenario=flat-5000
BenchmarkSaxonVsPhoxtrot -wi 1 -i 1 -w 300ms -r 500ms
```

After the run it logs the Saxon and the phoxtrot score of every benchmark with
an `xsltProcessor` parameter side by side, with the ratio phoxtrot / Saxon. The
JSON result is written to `target/jmh-result.json`.

JMH needs the benchmark list (`META-INF/BenchmarkList`) and the classes created
by its annotation processor. Maven creates them
(`mvn -pl ph-schematron-benchmarks compile`); an IDE that does not run
annotation processors deletes them again on a clean build.

## Benchmarks

| Class | What it measures |
|-------|------------------|
| `BenchmarkSaxonVsPhoxtrot` | Saxon vs. phoxtrot for every pipeline on an XSLT processor (`iso-schematron`, `schxslt-xslt1`, `schxslt`, `schxslt2`, `pure-xslt`) and three scenarios (`valid03`, `biicore-t01`, a generated flat document with 5,000 items): `compile` (new resource without cache, SCH&nbsp;&rarr;&nbsp;XSLT plus compilation) and `validate` (SVRL with a resource compiled once). `schxslt-xslt1` uses the XSLT&nbsp;1 copies of the test Schematrons. |
| `BenchmarkSchematronValidity` | End-to-end SCH&nbsp;&rarr;&nbsp;SVRL validation of one fixed schema/XML across **all** engines (`sch`, `schXslt`, `schXslt2`, `pureXPath`, `pureSaxon`), fresh resource per iteration (includes compile cost). |
| `BenchmarkXsltVsSaxon` | Head-to-head of the ISO XSLT pipeline (`SchematronResourceSCH`) vs. the pure-Java-to-XSLT&nbsp;3.0 pipeline (`SchematronResourcePureXslt`), in `cold` (per-invocation compile) and `warm` (validate only) profiles. |
| `BenchmarkPureXsltVersion` | The three XSLT language versions the pure-XSLT engine can emit (`1.0` / `2.0` / `3.0`), isolating the cost of the SVRL `location` fallback scaffolding lower versions require. `cold` and `warm` profiles. |
| `BenchmarkDomVsTinyTree` | The two XML-to-Saxon bridges used by the pure-XPath engine: a `org.w3c.dom` tree vs. the Saxon TinyTree DOM facade, parameterized by document size. |
| `BenchmarkPureEngines` | The two pure engines (`SchematronResourcePureXPath`, `SchematronResourcePureXslt`) on a generated flat document with many items: SVRL for a document where half of the items fail an assert (DOM and Saxon tree input) and `getSchematronValidity` for a valid DOM document. Bound/compiled once. |
| `BenchmarkManyFailures` | The three XSLT engines (`sch`, `schXslt`, `schXslt2`) on Saxon and on phoxtrot, on a generated flat document where half of the items fail an assert (`@Param` 1,000 / 5,000 items), so the SVRL `location` of many same named siblings is created. Compiled once. |
| `BenchmarkIsValidSchematronMulti` | `isValidSchematron()` (parse + bind cost, no validation) for a single schema across all engines. |
| `BenchmarkIsValidSchematron` | `isValidSchematron()` across the full curated set of valid schema files. |

The engines under comparison:

* `SchematronResourceSCH` &ndash; the original ISO Schematron XSLT stylesheet chain.
* `SchematronResourceSchXslt_XSLT1` &ndash; the SchXslt 1.x XSLT&nbsp;1 pipeline.
* `SchematronResourceSchXslt_XSLT2` &ndash; the SchXslt 1.x XSLT&nbsp;2 pipeline.
* `SchematronResourceSchXslt2` &ndash; the SchXslt 2.x pipeline.
* `SchematronResourcePureXPath` &ndash; pure-Java, XPath-only, no XSLT.
* `SchematronResourcePureXslt` &ndash; pure-Java schema walk emitting XSLT, run on Saxon or phoxtrot.
