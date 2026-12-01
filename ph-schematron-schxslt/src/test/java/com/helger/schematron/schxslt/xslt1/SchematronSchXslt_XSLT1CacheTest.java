/*
 * Copyright (C) 2020-2026 Philip Helger (www.helger.com)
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
package com.helger.schematron.schxslt.xslt1;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.api.xslt.ISchematronXSLTBasedProvider;
import com.helger.schematron.testfiles.SchematronTestHelper;
import com.helger.xml.transform.CollectingTransformErrorListener;

/**
 * Test class for class {@link SchematronSchXslt_XSLT1Cache}.
 *
 * @author Philip Helger
 */
public final class SchematronSchXslt_XSLT1CacheTest
{
  private static final ClassPathResource VALID_SCHEMATRON = new ClassPathResource ("external/schxslt-xslt1/order.sch",
                                                                                   SchematronTestHelper.getCL ());

  @Test
  public void testDefaultParameterIsCached () throws Exception
  {
    // The default parameter "schxslt.compile.metadata" must not prevent caching
    final SchematronSchXslt_XSLT1Cache aCache = new SchematronSchXslt_XSLT1Cache ();
    final ISchematronXSLTBasedProvider aProvider = SchematronResourceSchXslt_XSLT1.builder (VALID_SCHEMATRON)
                                                                                  .cache (aCache)
                                                                                  .build ()
                                                                                  .getXSLTProvider ();
    assertNotNull (aProvider);
    assertSame (aProvider,
                SchematronResourceSchXslt_XSLT1.builder (VALID_SCHEMATRON).cache (aCache).build ().getXSLTProvider ());
    assertEquals (1, aCache.size ());

    // Another phase is another cache entry
    final ISchematronXSLTBasedProvider aProvider2 = SchematronResourceSchXslt_XSLT1.builder (VALID_SCHEMATRON)
                                                                                   .phase ("lines-only")
                                                                                   .cache (aCache)
                                                                                   .build ()
                                                                                   .getXSLTProvider ();
    assertNotNull (aProvider2);
    assertNotSame (aProvider, aProvider2);
    assertEquals (2, aCache.size ());
  }

  @Test
  public void testInvalidSchematron ()
  {
    assertFalse (SchematronResourceSchXslt_XSLT1.builder (new ClassPathResource ("external/schxslt-xslt1/this.file.does.not.exists"))
                                                .useCache (false)
                                                .build ()
                                                .isValidSchematron ());
  }

  @Test
  public void testXSLTPreprocessor () throws Exception
  {
    for (final IReadableResource aRes : SchematronTestHelper.getAllValidSchematronXslt1Files ())
    {
      final CollectingTransformErrorListener aCEH = new CollectingTransformErrorListener ();
      final ISchematronXSLTBasedProvider aPreprocessor = SchematronSchXslt_XSLT1Config.builder (aRes)
                                                                                      .errorListener (aCEH)
                                                                                      .build ()
                                                                                      .compile ();
      assertNotNull ("Failed to parse: " + aRes + " - " + aCEH.getErrorList (), aPreprocessor);
      assertTrue (aRes.getPath (), aPreprocessor.isValidSchematron ());
      // SchXslt creates an XSLT 1.0
      assertEquals (aRes.getPath (), "1.0", aPreprocessor.getXSLTDocument ().getDocumentElement ().getAttribute ("version"));
    }
  }
}
