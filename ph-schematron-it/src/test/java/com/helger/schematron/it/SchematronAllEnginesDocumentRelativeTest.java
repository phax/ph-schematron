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

import java.io.File;

import org.jspecify.annotations.NonNull;
import org.junit.Test;

import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.ICommonsList;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.FileSystemResource;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.ISchematronResource;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.phoxtrot.PhoxtrotXsltProcessor;
import com.helger.schematron.purexslt.SchematronResourcePureXslt;
import com.helger.schematron.saxon.SaxonXsltProcessor;
import com.helger.schematron.sch.SchematronResourceSCH;
import com.helger.schematron.schxslt.xslt1.SchematronResourceSchXslt_XSLT1;
import com.helger.schematron.schxslt.xslt2.SchematronResourceSchXslt_XSLT2;
import com.helger.schematron.schxslt2.xslt.SchematronResourceSchXslt2;
import com.helger.schematron.svrl.SVRLFailedAssert;
import com.helger.schematron.svrl.SVRLHelper;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;

/**
 * Verifies that a relative URI in <code>document()</code> resolves relative to the Schematron on
 * every XSLT based engine and every XSLT processor (#208: phoxtrot reported XTDE1162, because the
 * created XSLT was compiled without a system ID).
 *
 * @author Philip Helger
 */
public final class SchematronAllEnginesDocumentRelativeTest
{
  private static final ISchematronXsltProcessor SAXON = new SaxonXsltProcessor ();
  private static final ISchematronXsltProcessor PHOXTROT = new PhoxtrotXsltProcessor ();
  private static final String PATH = "external/document-relative/";
  private static final File DIR = new File ("../ph-schematron-testfiles/src/main/resources/" + PATH);
  private static final IReadableResource XML = new ClassPathResource (PATH + "document-relative.xml");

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
  private static ICommonsList <Engine> _engines (@NonNull final IReadableResource aSCH,
                                                 @NonNull final IReadableResource aSCHXslt1)
  {
    final ICommonsList <Engine> ret = new CommonsArrayList <> ();
    for (final ISchematronXsltProcessor aProcessor : new ISchematronXsltProcessor [] { SAXON, PHOXTROT })
    {
      final String sSuffix = " (" + aProcessor.getID () + ", " + aSCH.getResourceID () + ")";
      ret.add (new Engine ("pure-xslt" + sSuffix,
                           SchematronResourcePureXslt.builder (aSCH).xsltProcessor (aProcessor).build ()));
      ret.add (new Engine ("iso-schematron" + sSuffix,
                           SchematronResourceSCH.builder (aSCH).xsltProcessor (aProcessor).build ()));
      ret.add (new Engine ("schxslt" + sSuffix,
                           SchematronResourceSchXslt_XSLT2.builder (aSCH).xsltProcessor (aProcessor).build ()));
      ret.add (new Engine ("schxslt-xslt1" + sSuffix,
                           SchematronResourceSchXslt_XSLT1.builder (aSCHXslt1).xsltProcessor (aProcessor).build ()));
      ret.add (new Engine ("schxslt2" + sSuffix,
                           SchematronResourceSchXslt2.builder (aSCH).xsltProcessor (aProcessor).build ()));
    }
    return ret;
  }

  private static void _validate (@NonNull final IReadableResource aSCH,
                                 @NonNull final IReadableResource aSCHXslt1) throws Exception
  {
    assertTrue (aSCH.exists ());
    assertTrue (aSCHXslt1.exists ());
    for (final Engine aEngine : _engines (aSCH, aSCHXslt1))
    {
      assertTrue ("Engine " + aEngine.m_sDisplayName + " is invalid", aEngine.m_aResource.isValidSchematron ());

      final SchematronOutputType aSVRL = aEngine.m_aResource.applySchematronValidationToSVRL (XML);
      assertNotNull ("Engine " + aEngine.m_sDisplayName + " produced no SVRL", aSVRL);

      // Only the code "X" is not in the code list
      final ICommonsList <SVRLFailedAssert> aFailedAsserts = SVRLHelper.getAllFailedAssertions (aSVRL);
      assertEquals ("Engine " + aEngine.m_sDisplayName, 1, aFailedAsserts.size ());
      assertEquals ("Engine " + aEngine.m_sDisplayName, "CODE-KNOWN", aFailedAsserts.getFirstOrNull ().getID ());
    }
  }

  @Test
  public void testClassPath () throws Exception
  {
    _validate (new ClassPathResource (PATH + "document-relative.sch"),
               new ClassPathResource (PATH + "document-relative-xslt1.sch"));
  }

  @Test
  public void testFileSystem () throws Exception
  {
    _validate (new FileSystemResource (new File (DIR, "document-relative.sch")),
               new FileSystemResource (new File (DIR, "document-relative-xslt1.sch")));
  }
}
