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

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;
import org.w3c.dom.Document;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.io.resource.inmemory.ReadableResourceByteArray;
import com.helger.schematron.ESchematronEngine;
import com.helger.schematron.ISchematronResource;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.api.xslt.processor.SchematronXsltProcessorRegistry;
import com.helger.schematron.errorhandler.DoNothingPSErrorHandler;
import com.helger.schematron.purexslt.SchematronResourcePureXslt;
import com.helger.schematron.sch.SchematronResourceSCH;
import com.helger.schematron.schxslt.xslt1.SchematronResourceSchXslt_XSLT1;
import com.helger.schematron.schxslt.xslt2.SchematronResourceSchXslt_XSLT2;
import com.helger.schematron.schxslt2.xslt.SchematronResourceSchXslt2;
import com.helger.schematron.testfiles.SchematronTestHelper;
import com.helger.xml.serialize.read.DOMReader;
import com.helger.xml.transform.DoNothingTransformErrorListener;

/**
 * Saxon against phoxtrot for every pipeline that runs on an XSLT processor
 * (<code>iso-schematron</code>, <code>schxslt-xslt1</code>, <code>schxslt</code>,
 * <code>schxslt2</code> and <code>pure-xslt</code>), each with the same Schematron and XML on both
 * processors:
 * <ul>
 * <li>{@code compile} - a new resource without cache, compiled by <code>isValidSchematron ()</code>:
 * the Schematron to XSLT conversion plus the compilation of the created XSLT.</li>
 * <li>{@code validate} - the SVRL of one document with a resource compiled once in the setup.</li>
 * </ul>
 * The <code>schxslt-xslt1</code> pipeline accepts only the <code>xslt</code> query binding, so it
 * uses the XSLT 1 copies of the test Schematrons (see
 * {@link SchematronTestHelper#getAllValidSchematronXslt1Files()}) and the flat Schematron with the
 * <code>xslt</code> query binding. Use {@link MainRunBenchmarks} to run it from the IDE with a
 * comparison table.
 *
 * @author Philip Helger
 */
@NotThreadSafe
@State (Scope.Benchmark)
@BenchmarkMode (Mode.AverageTime)
@OutputTimeUnit (TimeUnit.MILLISECONDS)
@Warmup (iterations = 3, time = 1)
@Measurement (iterations = 5, time = 1)
@Fork (1)
public class BenchmarkSaxonVsPhoxtrot
{
  private static final String BASE_PATH = "external/";
  private static final String BASE_PATH_SCHXSLT_XSLT1 = "external/schxslt-xslt1/";
  private static final String FLAT_PREFIX = "flat-";
  private static final String BASE_URI = "urn:benchmark";

  /** The XSLT processor */
  @Param ({ "saxon", "phoxtrot" })
  public String xsltProcessor;

  /** The ID of the {@link ESchematronEngine} */
  @Param ({ "iso-schematron", "schxslt-xslt1", "schxslt", "schxslt2", "pure-xslt" })
  public String engine;

  /**
   * <code>valid03</code>: a small Schematron with a small document; <code>biicore-t01</code>: the
   * BII core rules of an order (many rules) on an order; <code>flat-N</code>: a generated flat
   * document with N items, half of them failing an assert.
   */
  @Param ({ "valid03", "biicore-t01", "flat-5000" })
  public String scenario;

  private ESchematronEngine m_eEngine;
  private ISchematronXsltProcessor m_aXsltProcessor;
  private IReadableResource m_aSCH;
  private Document m_aXmlDom;
  private ISchematronResource m_aCompiled;

  private static String _createFlatSchematron (final String sQueryBinding)
  {
    // XPath 1.0 only, so that it runs on all pipelines
    return "<?xml version='1.0' encoding='UTF-8'?>\n" +
           "<iso:schema xmlns:iso='http://purl.oclc.org/dsdl/schematron' queryBinding='" +
           sQueryBinding +
           "'>\n" +
           "  <iso:let name='total' value='count(/root/item)'/>\n" +
           "  <iso:pattern id='root'>\n" +
           "    <iso:rule context='/root'>\n" +
           "      <iso:assert test='$total &gt; 0'>total must be positive</iso:assert>\n" +
           "    </iso:rule>\n" +
           "  </iso:pattern>\n" +
           "  <iso:pattern id='items'>\n" +
           "    <iso:rule context='item'>\n" +
           "      <iso:let name='v' value='number(value)'/>\n" +
           "      <iso:assert test='@id'>item must have an id</iso:assert>\n" +
           "      <iso:assert test='$v &gt;= 0'>value of <iso:value-of select='@id'/> must be non-negative</iso:assert>\n" +
           "      <iso:report test='$v = -1'>value minus one in <iso:name/></iso:report>\n" +
           "    </iso:rule>\n" +
           "  </iso:pattern>\n" +
           "</iso:schema>";
  }

  private static byte [] _createFlatXml (final int nItemCount)
  {
    final StringBuilder aSB = new StringBuilder (64 + nItemCount * 64);
    aSB.append ("<?xml version='1.0' encoding='UTF-8'?>\n<root>\n");
    for (int i = 0; i < nItemCount; i++)
    {
      // Every second item has a negative value
      final int nValue = (i % 2) == 0 ? i : -i;
      aSB.append ("  <item id='item-").append (i).append ("'><value>").append (nValue).append ("</value></item>\n");
    }
    aSB.append ("</root>\n");
    return aSB.toString ().getBytes (StandardCharsets.UTF_8);
  }

  private static ClassPathResource _getSchematronFile (final ESchematronEngine eEngine, final String sPath)
  {
    // The XSLT 1 pipeline needs the copy with the "xslt" query binding
    final String sBasePath = eEngine == ESchematronEngine.SCHXSLT1_XSLT1 ? BASE_PATH_SCHXSLT_XSLT1 : BASE_PATH;
    return new ClassPathResource (sBasePath + "test-sch/" + sPath, SchematronTestHelper.getCL ());
  }

  private static ISchematronResource _createResource (final ESchematronEngine eEngine,
                                                      final IReadableResource aSCH,
                                                      final ISchematronXsltProcessor aXsltProcessor)
  {
    return switch (eEngine)
    {
      case ISO_SCHEMATRON -> SchematronResourceSCH.builder (aSCH)
                                                  .useCache (false)
                                                  .errorListener (new DoNothingTransformErrorListener ())
                                                  .xsltProcessor (aXsltProcessor)
                                                  .build ();
      case SCHXSLT1_XSLT1 -> SchematronResourceSchXslt_XSLT1.builder (aSCH)
                                                            .useCache (false)
                                                            .errorListener (new DoNothingTransformErrorListener ())
                                                            .xsltProcessor (aXsltProcessor)
                                                            .build ();
      case SCHXSLT1 -> SchematronResourceSchXslt_XSLT2.builder (aSCH)
                                                      .useCache (false)
                                                      .errorListener (new DoNothingTransformErrorListener ())
                                                      .xsltProcessor (aXsltProcessor)
                                                      .build ();
      case SCHXSLT2 -> SchematronResourceSchXslt2.builder (aSCH)
                                                 .useCache (false)
                                                 .errorListener (new DoNothingTransformErrorListener ())
                                                 .xsltProcessor (aXsltProcessor)
                                                 .build ();
      case PURE_XSLT -> SchematronResourcePureXslt.builder (aSCH)
                                                  .useCache (false)
                                                  .errorHandler (new DoNothingPSErrorHandler ())
                                                  .xsltProcessor (aXsltProcessor)
                                                  .build ();
      default -> throw new IllegalArgumentException ("The engine '" +
                                                     eEngine.getID () +
                                                     "' does not run on an XSLT processor");
    };
  }

  @Setup
  public void setup () throws Exception
  {
    m_eEngine = ESchematronEngine.getFromIDOrNull (engine);
    if (m_eEngine == null)
      throw new IllegalArgumentException ("Unknown engine '" + engine + "'");
    m_aXsltProcessor = SchematronXsltProcessorRegistry.getProcessorOfIDOrDefault (xsltProcessor);

    if (scenario.startsWith (FLAT_PREFIX))
    {
      final String sQueryBinding = m_eEngine == ESchematronEngine.SCHXSLT1_XSLT1 ? "xslt" : "xslt2";
      m_aSCH = new ReadableResourceByteArray ("flat.sch",
                                              _createFlatSchematron (sQueryBinding).getBytes (StandardCharsets.UTF_8),
                                              false);
      m_aXmlDom = DOMReader.readXMLDOM (_createFlatXml (Integer.parseInt (scenario.substring (FLAT_PREFIX.length ()))));
    }
    else
    {
      final String sSCHPath;
      final String sXmlPath;
      switch (scenario)
      {
        case "valid03":
          sSCHPath = "valid03.sch";
          sXmlPath = "valid03.xml";
          break;
        case "biicore-t01":
          sSCHPath = "biicore/BIICORE-UBL-T01.sch";
          sXmlPath = "BII03 Order example 01.xml";
          break;
        default:
          throw new IllegalArgumentException ("Unknown scenario '" + scenario + "'");
      }
      m_aSCH = _getSchematronFile (m_eEngine, sSCHPath);
      m_aXmlDom = DOMReader.readXMLDOM (new ClassPathResource (BASE_PATH + "test-xml/" + sXmlPath,
                                                               SchematronTestHelper.getCL ()));
    }
    if (m_aXmlDom == null)
      throw new IllegalStateException ("Failed to read the XML of scenario '" + scenario + "'");

    // Compile before the measurement
    m_aCompiled = _createResource (m_eEngine, m_aSCH, m_aXsltProcessor);
    if (!m_aCompiled.isValidSchematron ())
      throw new IllegalStateException ("Invalid Schematron for " + engine + " on " + xsltProcessor);
    // Fail early instead of measuring an exception
    if (m_aCompiled.applySchematronValidationToSVRL (m_aXmlDom, BASE_URI) == null)
      throw new IllegalStateException ("No SVRL for " + engine + " on " + xsltProcessor);
  }

  @Benchmark
  public void compile (final Blackhole bh)
  {
    bh.consume (_createResource (m_eEngine, m_aSCH, m_aXsltProcessor).isValidSchematron ());
  }

  @Benchmark
  public void validate (final Blackhole bh) throws Exception
  {
    bh.consume (m_aCompiled.applySchematronValidationToSVRL (m_aXmlDom, BASE_URI));
  }
}
