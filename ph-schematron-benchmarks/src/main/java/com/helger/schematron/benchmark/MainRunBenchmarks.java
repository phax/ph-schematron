/*
 * Copyright (C) 2026 Philip Helger (www.helger.com)
 * philip[at]helger[dot]com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.helger.schematron.benchmark;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;

import org.openjdk.jmh.infra.BenchmarkParams;
import org.openjdk.jmh.results.Result;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.CommandLineOptions;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.CommonsHashMap;
import com.helger.collection.commons.CommonsLinkedHashMap;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsMap;
import com.helger.collection.commons.ICommonsOrderedMap;
import com.helger.schematron.phoxtrot.PhoxtrotXsltProcessor;
import com.helger.schematron.saxon.SaxonXsltProcessor;

/**
 * Runs JMH benchmarks of this module from within the IDE (in the IDE: "Run as Java Application")
 * and prints the Saxon and phoxtrot score of every benchmark with an <code>xsltProcessor</code>
 * parameter side by side. Without arguments {@link BenchmarkSaxonVsPhoxtrot} is run; otherwise the
 * arguments are the usual JMH command line, e.g. <code>BenchmarkManyFailures</code> or
 * <code>BenchmarkSaxonVsPhoxtrot -p engine=schxslt-xslt1 -p scenario=flat-5000</code>. The JSON
 * result is written to <code>target/jmh-result.json</code>.
 * <p>
 * JMH needs the benchmark list and the classes created by its annotation processor. Maven creates
 * them (<code>mvn -pl ph-schematron-benchmarks compile</code>); if the IDE does not run annotation
 * processors, a clean build of the IDE deletes them again.
 *
 * @author Philip Helger
 */
public final class MainRunBenchmarks
{
  private static final Logger LOGGER = LoggerFactory.getLogger (MainRunBenchmarks.class);
  private static final String PARAM_XSLT_PROCESSOR = "xsltProcessor";
  private static final String RESULT_FILE = "target/jmh-result.json";

  private MainRunBenchmarks ()
  {}

  /**
   * @return The benchmark (simple class name and method) and all parameters except the XSLT
   *         processor.
   */
  private static String _getComparisonKey (final BenchmarkParams aParams)
  {
    final String sBenchmark = aParams.getBenchmark ();
    // Strip the package
    final int nClassStart = sBenchmark.lastIndexOf ('.', sBenchmark.lastIndexOf ('.') - 1);
    final StringBuilder aSB = new StringBuilder (sBenchmark.substring (nClassStart + 1));
    for (final String sKey : aParams.getParamsKeys ())
      if (!PARAM_XSLT_PROCESSOR.equals (sKey))
        aSB.append (' ').append (sKey).append ('=').append (aParams.getParam (sKey));
    return aSB.toString ();
  }

  private static void _logComparison (final Collection <RunResult> aRunResults)
  {
    // Comparison key to XSLT processor ID to result
    final ICommonsOrderedMap <String, ICommonsMap <String, Result <?>>> aMap = new CommonsLinkedHashMap <> ();
    for (final RunResult aRunResult : aRunResults)
    {
      final BenchmarkParams aParams = aRunResult.getParams ();
      final String sXsltProcessor = aParams.getParam (PARAM_XSLT_PROCESSOR);
      if (sXsltProcessor != null)
        aMap.computeIfAbsent (_getComparisonKey (aParams), k -> new CommonsHashMap <> ())
            .put (sXsltProcessor, aRunResult.getPrimaryResult ());
    }
    if (aMap.isEmpty ())
    {
      LOGGER.info ("None of the benchmarks has the parameter '" + PARAM_XSLT_PROCESSOR + "' - nothing to compare");
      return;
    }

    int nKeyWidth = 0;
    for (final String sKey : aMap.keySet ())
      nKeyWidth = Math.max (nKeyWidth, sKey.length ());

    final ICommonsList <String> aLines = new CommonsArrayList <> ();
    aLines.add (String.format (Locale.ROOT,
                               "%-" + nKeyWidth + "s  %14s  %14s  %9s  %s",
                               "Benchmark",
                               SaxonXsltProcessor.ID,
                               PhoxtrotXsltProcessor.ID,
                               "phox/sax",
                               "Unit"));
    for (final Map.Entry <String, ICommonsMap <String, Result <?>>> aEntry : aMap.entrySet ())
    {
      final Result <?> aSaxon = aEntry.getValue ().get (SaxonXsltProcessor.ID);
      final Result <?> aPhoxtrot = aEntry.getValue ().get (PhoxtrotXsltProcessor.ID);
      final double dSaxon = aSaxon == null ? Double.NaN : aSaxon.getScore ();
      final double dPhoxtrot = aPhoxtrot == null ? Double.NaN : aPhoxtrot.getScore ();
      final String sUnit = aSaxon != null ? aSaxon.getScoreUnit () : aPhoxtrot != null ? aPhoxtrot.getScoreUnit () : "";
      aLines.add (String.format (Locale.ROOT,
                                 "%-" + nKeyWidth + "s  %14.3f  %14.3f  %9.2f  %s",
                                 aEntry.getKey (),
                                 Double.valueOf (dSaxon),
                                 Double.valueOf (dPhoxtrot),
                                 Double.valueOf (dPhoxtrot / dSaxon),
                                 sUnit));
    }
    LOGGER.info ("Saxon vs. phoxtrot (phox/sax > 1 means phoxtrot is slower for time based modes):\n" +
                 String.join ("\n", aLines));
  }

  public static void main (final String [] args) throws Exception
  {
    if (MainRunBenchmarks.class.getResource ("/META-INF/BenchmarkList") == null)
    {
      LOGGER.error ("The JMH benchmark list '/META-INF/BenchmarkList' is not on the class path. Run 'mvn -pl ph-schematron-benchmarks compile' (or enable annotation processing in the IDE) first.");
      return;
    }

    final String [] aArgs = args.length > 0 ? args : new String [] { BenchmarkSaxonVsPhoxtrot.class.getSimpleName () };
    final CommandLineOptions aCmdLineOptions = new CommandLineOptions (aArgs);
    // Keep the JMH output readable; this replaces the JVM arguments to append of the command line, so they are added
    // again
    final ICommonsList <String> aJvmArgsAppend = new CommonsArrayList <> ("-Dorg.slf4j.simpleLogger.defaultLogLevel=warn");
    if (aCmdLineOptions.getJvmArgsAppend ().hasValue ())
      aJvmArgsAppend.addAll (aCmdLineOptions.getJvmArgsAppend ().get ());
    final Options aOptions = new OptionsBuilder ().parent (aCmdLineOptions)
                                                  .jvmArgsAppend (aJvmArgsAppend.toArray (new String [0]))
                                                  .result (RESULT_FILE)
                                                  .resultFormat (ResultFormatType.JSON)
                                                  .build ();
    _logComparison (new Runner (aOptions).run ());
    LOGGER.info ("The JMH result is in '" + RESULT_FILE + "'");
  }
}
