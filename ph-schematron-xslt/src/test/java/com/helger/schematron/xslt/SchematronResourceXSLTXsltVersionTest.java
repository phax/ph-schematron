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
package com.helger.schematron.xslt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import com.helger.io.resource.IReadableResource;
import com.helger.io.resource.inmemory.ReadableResourceString;
import com.helger.schematron.EXsltVersion;
import com.helger.xml.transform.CollectingTransformErrorListener;

/**
 * Test class for the XSLT version check of {@link SchematronResourceXSLT} and
 * {@link SchematronXSLTConfig}.
 *
 * @author Philip Helger
 */
public final class SchematronResourceXSLTXsltVersionTest
{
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
  private static SchematronResourceXSLT _createResource (@NonNull final String sDeclaredVersion,
                                                         @Nullable final EXsltVersion eExpected,
                                                         @NonNull final CollectingTransformErrorListener aErrorListener)
  {
    return SchematronResourceXSLT.builder (_createStylesheet (sDeclaredVersion))
                                 .xsltVersion (eExpected)
                                 .errorListener (aErrorListener)
                                 .useCache (false)
                                 .build ();
  }

  @Test
  public void testResource ()
  {
    // Run on the XSLT processor of the class path - Saxon and phoxtrot both run XSLT 1.0 to 3.0
    CollectingTransformErrorListener aEL = new CollectingTransformErrorListener ();
    assertTrue (_createResource ("1.0", EXsltVersion.XSLT_3_0, aEL).isValidSchematron ());
    assertTrue (aEL.getErrorList ().toString (), aEL.getErrorList ().isEmpty ());

    aEL = new CollectingTransformErrorListener ();
    assertTrue (_createResource ("2.0", EXsltVersion.XSLT_2_0, aEL).isValidSchematron ());
    assertTrue (aEL.getErrorList ().isEmpty ());

    // No check
    aEL = new CollectingTransformErrorListener ();
    assertTrue (_createResource ("3.0", null, aEL).isValidSchematron ());
    assertTrue (aEL.getErrorList ().isEmpty ());

    // Stylesheet newer than expected
    aEL = new CollectingTransformErrorListener ();
    final SchematronResourceXSLT aRes = _createResource ("3.0", EXsltVersion.XSLT_2_0, aEL);
    assertEquals (EXsltVersion.XSLT_2_0, aRes.getXsltVersion ());
    assertFalse (aRes.isValidSchematron ());
    assertEquals (1, aEL.getErrorList ().size ());
    assertTrue (aEL.getErrorList ().getFirstOrNull ().getAsString (Locale.ROOT).contains ("declares XSLT 3.0"));
  }

  @Test
  public void testCacheKey ()
  {
    final IReadableResource aRes = _createStylesheet ("2.0");
    final SchematronXSLTConfig aNoVersion = SchematronXSLTConfig.builder (aRes).build ();
    final SchematronXSLTConfig aVersion2 = SchematronXSLTConfig.builder (aRes).xsltVersion (EXsltVersion.XSLT_2_0).build ();
    final SchematronXSLTConfig aVersion3 = SchematronXSLTConfig.builder (aRes).xsltVersion (EXsltVersion.XSLT_3_0).build ();
    assertFalse (aNoVersion.getCacheKey ().equals (aVersion2.getCacheKey ()));
    assertFalse (aVersion2.getCacheKey ().equals (aVersion3.getCacheKey ()));
    assertEquals (aVersion2.getCacheKey (), aVersion2.toBuilder ().build ().getCacheKey ());
    assertEquals (EXsltVersion.XSLT_2_0, aVersion2.toBuilder ().build ().getXsltVersion ());
  }
}
