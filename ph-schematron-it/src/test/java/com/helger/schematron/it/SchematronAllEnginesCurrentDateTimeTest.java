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
package com.helger.schematron.it;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.CommonsHashMap;
import com.helger.collection.commons.CommonsTreeSet;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsMap;
import com.helger.collection.commons.ICommonsSortedSet;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.ISchematronResource;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.phoxtrot.PhoxtrotXsltProcessor;
import com.helger.schematron.purexslt.SchematronResourcePureXslt;
import com.helger.schematron.saxon.SaxonXsltProcessor;
import com.helger.schematron.sch.SchematronResourceSCH;
import com.helger.schematron.schxslt.xslt2.SchematronResourceSchXslt_XSLT2;
import com.helger.schematron.schxslt2.xslt.SchematronResourceSchXslt2;
import com.helger.schematron.svrl.SVRLFailedAssert;
import com.helger.schematron.svrl.SVRLHelper;
import com.helger.schematron.svrl.SVRLSuccessfulReport;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;

/**
 * Verifies that the clock of the XSLT based engines sets the current date and time and the implicit
 * time zone of the validation on every XSLT processor (phive issue #44: an issue date without a time
 * zone compared with <code>current-date()</code>).
 *
 * @author Philip Helger
 */
public final class SchematronAllEnginesCurrentDateTimeTest
{
  private static final ISchematronXsltProcessor SAXON = new SaxonXsltProcessor ();
  private static final ISchematronXsltProcessor PHOXTROT = new PhoxtrotXsltProcessor ();
  private static final IReadableResource SCH = new ClassPathResource ("external/current-date-time/current-date-time.sch");
  private static final IReadableResource XML = new ClassPathResource ("external/current-date-time/current-date-time.xml");
  // 22:00 in UTC is already 3 December in Riyadh (UTC+3)
  private static final Instant NOW = Instant.parse ("2026-12-02T22:00:00Z");

  private static final class Engine
  {
    final String m_sDisplayName;
    final ISchematronResource m_aResource;

    Engine (@NonNull final String sDisplayName, @NonNull final ISchematronResource aResource)
    {
      m_sDisplayName = sDisplayName;
      m_aResource = aResource;
    }
  }

  @NonNull
  private static ICommonsList <Engine> _engines (@Nullable final Clock aClock)
  {
    final ICommonsList <Engine> ret = new CommonsArrayList <> ();
    for (final ISchematronXsltProcessor aProcessor : new ISchematronXsltProcessor [] { SAXON, PHOXTROT })
    {
      final String sSuffix = " (" + aProcessor.getID () + ")";
      ret.add (new Engine ("pure-xslt" + sSuffix,
                           SchematronResourcePureXslt.builder (SCH).xsltProcessor (aProcessor).clock (aClock).build ()));
      ret.add (new Engine ("iso-schematron" + sSuffix,
                           SchematronResourceSCH.builder (SCH).xsltProcessor (aProcessor).clock (aClock).build ()));
      ret.add (new Engine ("schxslt" + sSuffix,
                           SchematronResourceSchXslt_XSLT2.builder (SCH)
                                                          .xsltProcessor (aProcessor)
                                                          .clock (aClock)
                                                          .build ()));
      ret.add (new Engine ("schxslt2" + sSuffix,
                           SchematronResourceSchXslt2.builder (SCH).xsltProcessor (aProcessor).clock (aClock).build ()));
    }
    return ret;
  }

  private static void _validate (@NonNull final Clock aClock,
                                 @NonNull final ICommonsSortedSet <String> aExpectedFailedAssertIDs,
                                 @NonNull final String sExpectedTimezone,
                                 @NonNull final String sExpectedNow) throws Exception
  {
    for (final Engine aEngine : _engines (aClock))
    {
      // Twice, because Saxon allows to set the current date and time only once per transformer
      for (int i = 0; i < 2; ++i)
      {
        final SchematronOutputType aSVRL = aEngine.m_aResource.applySchematronValidationToSVRL (XML);
        assertNotNull ("Engine " + aEngine.m_sDisplayName + " produced no SVRL", aSVRL);

        assertEquals ("Engine " + aEngine.m_sDisplayName,
                      aExpectedFailedAssertIDs,
                      new CommonsTreeSet <> (SVRLHelper.getAllFailedAssertions (aSVRL)
                                                       .getAllMapped (SVRLFailedAssert::getID)));

        final ICommonsMap <String, String> aReports = new CommonsHashMap <> ();
        for (final SVRLSuccessfulReport aReport : SVRLHelper.getAllSuccessfulReports (aSVRL))
          aReports.put (aReport.getID (), aReport.getText ());
        assertEquals ("Engine " + aEngine.m_sDisplayName, sExpectedTimezone, aReports.get ("TIMEZONE"));
        assertEquals ("Engine " + aEngine.m_sDisplayName, sExpectedNow, aReports.get ("NOW"));
      }
    }
  }

  @Test
  public void testTimeZoneOfTheRules () throws Exception
  {
    // The issue date is today in Riyadh
    _validate (Clock.fixed (NOW, ZoneId.of ("Asia/Riyadh")),
               new CommonsTreeSet <> (),
               "PT3H",
               "2026-12-03T01:00:00+03:00");
  }

  @Test
  public void testUTC () throws Exception
  {
    // The issue date is tomorrow in UTC
    _validate (Clock.fixed (NOW, ZoneOffset.UTC),
               new CommonsTreeSet <> ("NOT-IN-FUTURE"),
               "PT0S",
               "2026-12-02T22:00:00Z");
  }

  @Test
  public void testNoClock () throws Exception
  {
    // The default of the XSLT processor: the system clock and the default time zone
    for (final Engine aEngine : _engines (null))
    {
      final SchematronOutputType aSVRL = aEngine.m_aResource.applySchematronValidationToSVRL (XML);
      assertNotNull ("Engine " + aEngine.m_sDisplayName + " produced no SVRL", aSVRL);
      assertTrue ("Engine " + aEngine.m_sDisplayName,
                  SVRLHelper.getAllSuccessfulReports (aSVRL)
                            .containsAny (x -> "NOW".equals (x.getID ()) && x.getText ().startsWith ("20")));
    }
  }
}
