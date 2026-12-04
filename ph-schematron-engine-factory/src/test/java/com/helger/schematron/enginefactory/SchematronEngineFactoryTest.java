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
package com.helger.schematron.enginefactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.w3c.dom.Document;

import com.helger.diagnostics.error.list.IErrorList;
import com.helger.io.resource.FileSystemResource;
import com.helger.schematron.ESchematronEngine;
import com.helger.schematron.EXsltVersion;
import com.helger.schematron.api.xslt.XsltStylesheetVersionHelper;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.api.xslt.processor.SchematronXsltProcessorRegistry;
import com.helger.schematron.phoxtrot.PhoxtrotXsltProcessor;
import com.helger.schematron.saxon.SaxonXsltProcessor;

/**
 * Test class for class {@link SchematronEngineFactory}.
 *
 * @author Philip Helger
 */
public final class SchematronEngineFactoryTest
{
  private static final File SCH = new File ("src/test/resources/external/levels/levels.sch");
  // The same rules with the XSLT 1.0 query binding
  private static final File SCH_XSLT1 = new File ("src/test/resources/external/levels-xslt1/levels.sch");
  private static final File XML_VALID = new File ("src/test/resources/external/levels/valid.xml");
  private static final File XML_ERROR = new File ("src/test/resources/external/levels/error.xml");

  @Rule
  public final TemporaryFolder m_aTempFolder = new TemporaryFolder ();

  private static File _getSch (final ESchematronEngine eEngine)
  {
    return eEngine == ESchematronEngine.SCHXSLT1_XSLT1 ? SCH_XSLT1 : SCH;
  }

  private static void _assertValidatesCorrectly (final SchematronEngineResource aRes) throws Exception
  {
    assertNotNull (aRes);
    final IErrorList aErrors = aRes.errors ();
    assertFalse (aErrors.toString (), aRes.hasAnyError ());
    assertTrue (aRes.resource ().getSchematronValidity (new FileSystemResource (XML_VALID)).isValid ());
    assertTrue (aRes.resource ().getSchematronValidity (new FileSystemResource (XML_ERROR)).isInvalid ());
  }

  @Test
  public void testIsXsltCreating ()
  {
    assertFalse (SchematronEngineFactory.isXsltCreating (ESchematronEngine.PURE_XPATH));
    assertTrue (SchematronEngineFactory.isXsltCreating (ESchematronEngine.PURE_XSLT));
    assertTrue (SchematronEngineFactory.isXsltCreating (ESchematronEngine.ISO_SCHEMATRON));
    assertTrue (SchematronEngineFactory.isXsltCreating (ESchematronEngine.SCHXSLT1));
    assertTrue (SchematronEngineFactory.isXsltCreating (ESchematronEngine.SCHXSLT1_XSLT1));
    assertTrue (SchematronEngineFactory.isXsltCreating (ESchematronEngine.SCHXSLT2));
    assertFalse (SchematronEngineFactory.isXsltCreating (ESchematronEngine.XSLT_PREBUILT));

    assertEquals ("'pure-xslt', 'iso-schematron', 'schxslt-xslt1', 'schxslt', 'schxslt2'",
                  SchematronEngineFactory.getEngineIDsAsString (SchematronEngineFactory::isXsltCreating));
  }

  @Test
  public void testGetXsltProcessor ()
  {
    assertNull (SchematronEngineFactory.getXsltProcessor (ESchematronEngine.PURE_XPATH, SaxonXsltProcessor.ID));
    assertEquals (PhoxtrotXsltProcessor.ID,
                  SchematronEngineFactory.getXsltProcessor (ESchematronEngine.PURE_XSLT, PhoxtrotXsltProcessor.ID)
                                         .getID ());
    assertEquals (SaxonXsltProcessor.ID,
                  SchematronEngineFactory.getXsltProcessor (ESchematronEngine.ISO_SCHEMATRON, SaxonXsltProcessor.ID)
                                         .getID ());
    assertEquals (PhoxtrotXsltProcessor.ID,
                  SchematronEngineFactory.getXsltProcessor (ESchematronEngine.XSLT_PREBUILT, PhoxtrotXsltProcessor.ID)
                                         .getID ());

    // Both processors are on the test class path
    try
    {
      SchematronEngineFactory.getXsltProcessor (ESchematronEngine.SCHXSLT2, null);
      fail ();
    }
    catch (final IllegalStateException ex)
    {
      // expected
    }
    try
    {
      SchematronEngineFactory.getXsltProcessor (ESchematronEngine.SCHXSLT2, "unknown");
      fail ();
    }
    catch (final IllegalArgumentException ex)
    {
      // expected
    }
  }

  @Test
  public void testCreateResourceAllEngines () throws Exception
  {
    for (final ISchematronXsltProcessor aProcessor : SchematronXsltProcessorRegistry.getAllProcessors ())
      for (final ESchematronEngine eEngine : ESchematronEngine.values ())
        if (eEngine != ESchematronEngine.XSLT_PREBUILT)
        {
          final SchematronEngineSettings aSettings = new SchematronEngineSettings ().setEngine (eEngine)
                                                                                    .setXsltProcessor (aProcessor);
          _assertValidatesCorrectly (SchematronEngineFactory.createResource (_getSch (eEngine), aSettings));
        }
  }

  @Test
  public void testCreateXsltAndUsePrebuilt () throws Exception
  {
    for (final ISchematronXsltProcessor aProcessor : SchematronXsltProcessorRegistry.getAllProcessors ())
      for (final ESchematronEngine eEngine : ESchematronEngine.values ())
        if (SchematronEngineFactory.isXsltCreating (eEngine))
        {
          final SchematronEngineSettings aSettings = new SchematronEngineSettings ().setEngine (eEngine)
                                                                                    .setXsltProcessor (aProcessor);
          final Document aXslt = SchematronEngineFactory.createXsltDocument (new FileSystemResource (_getSch (eEngine)),
                                                                             aSettings,
                                                                             null);
          assertNotNull (eEngine + " / " + aProcessor.getID (), aXslt);

          final File aXsltFile = new File (m_aTempFolder.getRoot (), eEngine.getID () + ".xslt");
          SchematronXsltCreator.writeXsltDocument (aXslt, null, aXsltFile);

          _assertValidatesCorrectly (SchematronEngineFactory.createResource (aXsltFile,
                                                                             new SchematronEngineSettings ().setEngine (ESchematronEngine.XSLT_PREBUILT)
                                                                                                            .setXsltProcessor (aProcessor)));

          // The XSLT version check: the declared version and all newer ones are fine (an XSLT 1.0
          // stylesheet runs with the backwards compatible behaviour), older ones are not
          final EXsltVersion eDeclared = EXsltVersion.getFromDeclaredVersionOrNull (XsltStylesheetVersionHelper.getDeclaredVersion (aXslt));
          assertNotNull (eEngine.getID (), eDeclared);
          for (final EXsltVersion eExpected : EXsltVersion.values ())
          {
            final SchematronEngineResource aRes = SchematronEngineFactory.createResource (aXsltFile,
                                                                                          new SchematronEngineSettings ().setEngine (ESchematronEngine.XSLT_PREBUILT)
                                                                                                                         .setXsltProcessor (aProcessor)
                                                                                                                         .setXsltVersion (eExpected));
            if (eDeclared.isLE (eExpected))
              _assertValidatesCorrectly (aRes);
            else
            {
              assertTrue (eEngine.getID () + " as " + eExpected.getID (), aRes.hasAnyError ());
              assertFalse (aRes.resource ().isValidSchematron ());
            }
          }
        }
  }

  @Test
  public void testPureXsltVersion () throws Exception
  {
    for (final ISchematronXsltProcessor aProcessor : SchematronXsltProcessorRegistry.getAllProcessors ())
      for (final EXsltVersion eVersion : EXsltVersion.values ())
      {
        final SchematronEngineSettings aSettings = new SchematronEngineSettings ().setEngine (ESchematronEngine.PURE_XSLT)
                                                                                  .setXsltProcessor (aProcessor)
                                                                                  .setXsltVersion (eVersion);
        _assertValidatesCorrectly (SchematronEngineFactory.createResource (SCH, aSettings));

        final Document aXslt = SchematronEngineFactory.createXsltDocument (new FileSystemResource (SCH), aSettings, null);
        assertNotNull (aXslt);
        assertEquals (eVersion.getID (), XsltStylesheetVersionHelper.getDeclaredVersion (aXslt));
      }

    // Default
    final Document aXslt = SchematronEngineFactory.createXsltDocument (new FileSystemResource (SCH),
                                                                       new SchematronEngineSettings ().setEngine (ESchematronEngine.PURE_XSLT),
                                                                       null);
    assertNotNull (aXslt);
    assertEquals (EXsltVersion.DEFAULT.getID (), XsltStylesheetVersionHelper.getDeclaredVersion (aXslt));
  }

  @Test
  public void testGetXsltVersion ()
  {
    assertNull (SchematronEngineFactory.getXsltVersion (null));
    assertNull (SchematronEngineFactory.getXsltVersion (""));
    assertNull (SchematronEngineFactory.getXsltVersion ("  "));
    assertEquals (EXsltVersion.XSLT_1_0, SchematronEngineFactory.getXsltVersion ("1.0"));
    assertEquals (EXsltVersion.XSLT_2_0, SchematronEngineFactory.getXsltVersion ("2"));
    assertEquals (EXsltVersion.XSLT_3_0, SchematronEngineFactory.getXsltVersion (" 3.0 "));
    try
    {
      SchematronEngineFactory.getXsltVersion ("4.0");
      fail ();
    }
    catch (final IllegalArgumentException ex)
    {
      // expected
      assertTrue (ex.getMessage (), ex.getMessage ().contains ("'1.0', '2.0', '3.0'"));
    }
  }

  @Test
  public void testCreateXsltUnsupportedEngine () throws Exception
  {
    for (final ESchematronEngine eEngine : new ESchematronEngine [] { ESchematronEngine.PURE_XPATH,
                                                                      ESchematronEngine.XSLT_PREBUILT })
      try
      {
        SchematronEngineFactory.createXsltDocument (new FileSystemResource (SCH),
                                                    new SchematronEngineSettings ().setEngine (eEngine),
                                                    null);
        fail ();
      }
      catch (final SchematronToolException ex)
      {
        assertTrue (ex.getMessage ().contains (eEngine.getID ()));
      }
  }

  @Test
  public void testInvalidSchematron ()
  {
    final SchematronEngineResource aRes = SchematronEngineFactory.createResource (new File ("src/test/resources/external/catalog/catalog.xml"),
                                                                                  new SchematronEngineSettings ().setEngine (ESchematronEngine.PURE_XPATH));
    assertTrue (aRes.hasAnyError ());
  }
}
