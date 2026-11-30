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
package com.helger.schematron;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.helger.base.string.StringHelper;

/**
 * Test class for class {@link ESchematronEngine}.
 *
 * @author Philip Helger
 */
public final class ESchematronEngineTest
{
  @Test
  public void testBasic ()
  {
    for (final var e : ESchematronEngine.values ())
    {
      assertTrue (StringHelper.isNotEmpty (e.getID ()));
      assertSame (e, ESchematronEngine.getFromIDOrNull (e.getID ()));
    }
    // Additional ID
    assertSame (ESchematronEngine.ISO_SCHEMATRON, ESchematronEngine.getFromIDOrNull ("iso"));
    assertSame (ESchematronEngine.SCHXSLT1, ESchematronEngine.getFromIDOrNull ("schxslt-xslt2"));
    assertSame (ESchematronEngine.SCHXSLT1_XSLT1, ESchematronEngine.getFromIDOrNull ("schxslt1-xslt1"));
    // Case sensitive
    assertNull (ESchematronEngine.getFromIDOrNull ("ISO"));
  }

  @Test
  public void testXsltProcessorSelectable ()
  {
    assertFalse (ESchematronEngine.PURE_XPATH.isXsltProcessorSelectable ());
    assertTrue (ESchematronEngine.PURE_XSLT.isXsltProcessorSelectable ());
    assertTrue (ESchematronEngine.ISO_SCHEMATRON.isXsltProcessorSelectable ());
    assertTrue (ESchematronEngine.SCHXSLT1.isXsltProcessorSelectable ());
    assertTrue (ESchematronEngine.SCHXSLT1_XSLT1.isXsltProcessorSelectable ());
    assertTrue (ESchematronEngine.SCHXSLT2.isXsltProcessorSelectable ());
    assertTrue (ESchematronEngine.XSLT_PREBUILT.isXsltProcessorSelectable ());
  }
}
