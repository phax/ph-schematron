/*
 * Copyright (C) 2014-2026 Philip Helger (www.helger.com)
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
package com.helger.schematron.api.xslt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Locale;

import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.io.resource.IReadableResource;
import com.helger.io.resource.inmemory.ReadableResourceString;
import com.helger.schematron.EXsltVersion;
import com.helger.schematron.api.telemetry.ISchematronTemplateTelemetry;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.xml.serialize.read.DOMReader;
import com.helger.xml.transform.CollectingTransformErrorListener;

/**
 * Test class for class {@link XsltStylesheetVersionHelper}.
 *
 * @author Philip Helger
 */
public final class XsltStylesheetVersionHelperTest
{
  /**
   * An XSLT processor that only provides its ID and its highest XSLT version.
   */
  private static final class VersionOnlyXsltProcessor implements ISchematronXsltProcessor
  {
    private final EXsltVersion m_eMaxVersion;

    VersionOnlyXsltProcessor (@NonNull final EXsltVersion eMaxVersion)
    {
      m_eMaxVersion = eMaxVersion;
    }

    @NonNull
    public String getID ()
    {
      return "max" + m_eMaxVersion.getID ();
    }

    @NonNull
    public TransformerFactory getDefaultTransformerFactory ()
    {
      throw new UnsupportedOperationException ();
    }

    @NonNull
    public TransformerFactory createTransformerFactory (final boolean bEnableTracing)
    {
      throw new UnsupportedOperationException ();
    }

    @NonNull
    public Source createSourceForInternalDocument (@NonNull final Document aDoc, @Nullable final String sBaseUri)
    {
      throw new UnsupportedOperationException ();
    }

    @NonNull
    public Source getEffectiveSource (@NonNull final Source aSource, @NonNull final Transformer aTransformer)
    {
      throw new UnsupportedOperationException ();
    }

    public void installTemplateTelemetry (@NonNull final Transformer aTransformer,
                                          @NonNull final ISchematronTemplateTelemetry aTelemetry)
    {
      throw new UnsupportedOperationException ();
    }

    public void setCurrentDateTime (@NonNull final Transformer aTransformer, @NonNull final OffsetDateTime aValue)
    {
      throw new UnsupportedOperationException ();
    }

    public boolean isAllLocationFunctionsAvailable ()
    {
      return false;
    }

    @Override
    @NonNull
    public EXsltVersion getMaxSupportedXsltVersion ()
    {
      return m_eMaxVersion;
    }
  }

  @NonNull
  private static IReadableResource _createStylesheet (@NonNull final String sVersion)
  {
    return new ReadableResourceString ("test-" + sVersion + ".xslt",
                                       "<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='" +
                                                                     sVersion +
                                                                     "'><xsl:template match='/'><root/></xsl:template></xsl:stylesheet>",
                                       StandardCharsets.UTF_8);
  }

  @NonNull
  private static IReadableResource _createString (@NonNull final String sContent)
  {
    return new ReadableResourceString ("string.xslt", sContent, StandardCharsets.UTF_8);
  }

  @Test
  public void testGetDeclaredVersion ()
  {
    assertEquals ("1.0", XsltStylesheetVersionHelper.getDeclaredVersion (_createStylesheet ("1.0")));
    assertEquals ("3.0", XsltStylesheetVersionHelper.getDeclaredVersion (_createStylesheet (" 3.0 ")));
    assertEquals ("2.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createString ("<?xml version='1.0'?><!-- comment --><xsl:transform xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='2.0'/>")));
    // XSLT 3.0 package
    assertEquals ("3.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createString ("<xsl:package xmlns:xsl='http://www.w3.org/1999/XSL/Transform' name='urn:test' version='3.0'/>")));
    // Simplified stylesheet
    assertEquals ("1.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createString ("<html xmlns:xsl='http://www.w3.org/1999/XSL/Transform' xsl:version='1.0'/>")));
    // No version
    assertNull (XsltStylesheetVersionHelper.getDeclaredVersion (_createString ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform'/>")));
    // No XML
    assertNull (XsltStylesheetVersionHelper.getDeclaredVersion (_createString ("no XML")));
    assertNull (XsltStylesheetVersionHelper.getDeclaredVersion (_createString ("")));
  }

  @Test
  public void testGetXsltVersionErrorMessage ()
  {
    // Same version and older stylesheets are fine
    for (final EXsltVersion eExpected : EXsltVersion.values ())
      for (final EXsltVersion eDeclared : EXsltVersion.values ())
      {
        final String sMsg = XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createStylesheet (eDeclared.getID ()),
                                                                                     eExpected,
                                                                                     EXsltVersion.XSLT_3_0);
        if (eDeclared.isLE (eExpected))
          assertNull (eDeclared + " as " + eExpected, sMsg);
        else
          assertNotNull (eDeclared + " as " + eExpected, sMsg);
      }

    // Processor too old
    assertNotNull (XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createStylesheet ("3.0"),
                                                                           EXsltVersion.XSLT_3_0,
                                                                           EXsltVersion.XSLT_2_0));
    assertNull (XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createStylesheet ("1.0"),
                                                                        EXsltVersion.XSLT_2_0,
                                                                        EXsltVersion.XSLT_2_0));

    // Package
    assertNull (XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createString ("<xsl:package xmlns:xsl='http://www.w3.org/1999/XSL/Transform' name='urn:test' version='3.0'/>"),
                                                                        EXsltVersion.XSLT_3_0,
                                                                        EXsltVersion.XSLT_3_0));

    // A package with a lower version (like in the W3C XSLT 3.0 test suite) still requires XSLT 3.0
    final String sPackage20 = "<xsl:package xmlns:xsl='http://www.w3.org/1999/XSL/Transform' name='urn:test' version='2.0'/>";
    assertEquals ("2.0", XsltStylesheetVersionHelper.getDeclaredVersion (_createString (sPackage20)));
    assertNull (XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createString (sPackage20),
                                                                        EXsltVersion.XSLT_3_0,
                                                                        EXsltVersion.XSLT_3_0));
    String sMsg = XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createString (sPackage20),
                                                                          EXsltVersion.XSLT_2_0,
                                                                          EXsltVersion.XSLT_3_0);
    assertNotNull (sMsg);
    assertTrue (sMsg, sMsg.contains ("is an xsl:package, which requires XSLT 3.0"));

    // Unknown or missing version
    sMsg = XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createStylesheet ("4.0"),
                                                                          EXsltVersion.XSLT_3_0,
                                                                          EXsltVersion.XSLT_3_0);
    assertNotNull (sMsg);
    assertTrue (sMsg, sMsg.contains ("unsupported XSLT version '4.0'"));
    sMsg = XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createString ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform'/>"),
                                                                   EXsltVersion.XSLT_3_0,
                                                                   EXsltVersion.XSLT_3_0);
    assertNotNull (sMsg);
    assertTrue (sMsg, sMsg.contains ("declares no XSLT version"));

    // Not readable
    sMsg = XsltStylesheetVersionHelper.getXsltVersionErrorMessage (_createString ("no XML"),
                                                                   EXsltVersion.XSLT_3_0,
                                                                   EXsltVersion.XSLT_3_0);
    assertNotNull (sMsg);
    assertTrue (sMsg, sMsg.contains ("cannot be read"));
  }

  @NonNull
  private static Document _createDocument (@NonNull final String sXML)
  {
    final Document ret = DOMReader.readXMLDOM (sXML);
    assertNotNull (ret);
    return ret;
  }

  @Test
  public void testGetDeclaredVersionOfDocument ()
  {
    assertEquals ("3.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version=' 3.0 '/>")));
    assertEquals ("2.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createDocument ("<transform xmlns='http://www.w3.org/1999/XSL/Transform' version='2.0'/>")));
    assertEquals ("3.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createDocument ("<xsl:package xmlns:xsl='http://www.w3.org/1999/XSL/Transform' name='urn:test' version='3.0'/>")));
    assertEquals ("1.0",
                  XsltStylesheetVersionHelper.getDeclaredVersion (_createDocument ("<html xmlns:xsl='http://www.w3.org/1999/XSL/Transform' xsl:version='1.0'/>")));
    assertNull (XsltStylesheetVersionHelper.getDeclaredVersion (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform'/>")));
  }

  @Test
  public void testCheckXsltProcessorSupport ()
  {
    final ISchematronXsltProcessor aMax20 = new VersionOnlyXsltProcessor (EXsltVersion.XSLT_2_0);
    CollectingTransformErrorListener aEL = new CollectingTransformErrorListener ();
    assertTrue (XsltStylesheetVersionHelper.checkXsltProcessorSupport (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='2.0'/>"),
                                                                       "test",
                                                                       aMax20,
                                                                       aEL));
    assertTrue (aEL.getErrorList ().isEmpty ());

    // Unknown or missing versions are left to the XSLT processor
    assertTrue (XsltStylesheetVersionHelper.checkXsltProcessorSupport (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='4.0'/>"),
                                                                       "test",
                                                                       aMax20,
                                                                       aEL));
    assertTrue (XsltStylesheetVersionHelper.checkXsltProcessorSupport (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform'/>"),
                                                                       "test",
                                                                       aMax20,
                                                                       aEL));
    assertTrue (aEL.getErrorList ().isEmpty ());

    aEL = new CollectingTransformErrorListener ();
    assertFalse (XsltStylesheetVersionHelper.checkXsltProcessorSupport (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='3.0'/>"),
                                                                        "test",
                                                                        aMax20,
                                                                        aEL));
    assertEquals (1, aEL.getErrorList ().size ());
    assertTrue (aEL.getErrorList ().getFirstOrNull ().getAsString (Locale.ROOT).contains ("supports at most XSLT 2.0"));

    // A package with a lower version still requires XSLT 3.0
    final Document aPackage20 = _createDocument ("<xsl:package xmlns:xsl='http://www.w3.org/1999/XSL/Transform' name='urn:test' version='2.0'/>");
    aEL = new CollectingTransformErrorListener ();
    assertFalse (XsltStylesheetVersionHelper.checkXsltProcessorSupport (aPackage20, "test", aMax20, aEL));
    assertEquals (1, aEL.getErrorList ().size ());
    assertTrue (aEL.getErrorList ().getFirstOrNull ().getAsString (Locale.ROOT).contains ("is an xsl:package, which requires XSLT 3.0"));
    aEL = new CollectingTransformErrorListener ();
    assertTrue (XsltStylesheetVersionHelper.checkXsltProcessorSupport (aPackage20,
                                                                       "test",
                                                                       new VersionOnlyXsltProcessor (EXsltVersion.XSLT_3_0),
                                                                       aEL));
    assertTrue (aEL.getErrorList ().isEmpty ());

    // No error listener
    assertFalse (XsltStylesheetVersionHelper.checkXsltProcessorSupport (_createDocument ("<xsl:stylesheet xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='3.0'/>"),
                                                                        "test",
                                                                        aMax20,
                                                                        null));
  }
}
