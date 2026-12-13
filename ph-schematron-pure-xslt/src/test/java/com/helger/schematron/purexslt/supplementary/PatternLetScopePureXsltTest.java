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
package com.helger.schematron.purexslt.supplementary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import com.helger.io.resource.inmemory.ReadableResourceString;
import com.helger.schematron.exchange.PSReader;
import com.helger.schematron.model.PSSchema;
import com.helger.schematron.purexslt.SchematronResourcePureXslt;
import com.helger.schematron.purexslt.xslt.PureXsltStylesheetGenerator;
import com.helger.schematron.svrl.jaxb.FailedAssert;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;

/**
 * Pattern lets as defined by ISO/IEC 19757-3 (5.4.7): calculated with the context of the instance
 * document root and in scope in the rule contexts of their pattern. As with the ISO skeleton and
 * SchXslt they are global variables, also visible in other patterns.
 *
 * @author Philip Helger
 */
public final class PatternLetScopePureXsltTest
{
  private static final String XML = "<root mode='strict'><item/><item/><item/></root>";

  private static int _getFailedAssertCount (final String sSchematron) throws Exception
  {
    final SchematronResourcePureXslt aSch = SchematronResourcePureXslt.builder (ReadableResourceString.utf8 (sSchematron))
                                                                      .build ();
    assertTrue (aSch.isValidSchematron ());
    final SchematronOutputType aSVRL = aSch.applySchematronValidationToSVRL (ReadableResourceString.utf8 (XML));
    assertNotNull (aSVRL);
    int ret = 0;
    for (final Object aObj : aSVRL.getActivePatternOrActiveGroupAndFiredRule ())
      if (aObj instanceof FailedAssert)
        ret++;
    return ret;
  }

  @Test
  public void testRelativePatternLetUsesDocumentRoot () throws Exception
  {
    // Evaluated from the rule context (an item) the value would be 0
    final String sSchematron = "<schema xmlns='http://purl.oclc.org/dsdl/schematron' queryBinding='xslt2'>" +
                               "<pattern><let name='n' value='count(root/item)'/>" +
                               "<rule context='item'><assert test='$n = 3'>three items</assert></rule>" +
                               "</pattern></schema>";
    assertEquals (0, _getFailedAssertCount (sSchematron));
  }

  @Test
  public void testPatternLetInRuleContext () throws Exception
  {
    final String sSchematron = "<schema xmlns='http://purl.oclc.org/dsdl/schematron' queryBinding='xslt2'>" +
                               "<pattern><let name='strict' value=\"root/@mode = 'strict'\"/>" +
                               "<rule context='item[$strict]'><assert test='false()'>strict</assert></rule>" +
                               "</pattern></schema>";
    assertEquals (3, _getFailedAssertCount (sSchematron));
  }

  @Test
  public void testPatternLetInOtherPattern () throws Exception
  {
    final String sSchematron = "<schema xmlns='http://purl.oclc.org/dsdl/schematron' queryBinding='xslt2'>" +
                               "<pattern id='p1'><let name='strict' value=\"root/@mode = 'strict'\"/>" +
                               "<rule context='root'><assert test='$strict'>strict</assert></rule></pattern>" +
                               "<pattern id='p2'>" +
                               "<rule context='item'><assert test='not($strict)'>not strict</assert></rule>" +
                               "</pattern></schema>";
    assertEquals (3, _getFailedAssertCount (sSchematron));
  }

  @Test
  public void testDuplicatePatternLetName () throws Exception
  {
    final String sSchematron = "<schema xmlns='http://purl.oclc.org/dsdl/schematron' queryBinding='xslt2'>" +
                               "<pattern id='p1'><let name='x' value='1'/>" +
                               "<rule context='root'><assert test='$x = 1'>one</assert></rule></pattern>" +
                               "<pattern id='p2'><let name='x' value='2'/>" +
                               "<rule context='item'><assert test='$x = 2'>two</assert></rule></pattern>" +
                               "</schema>";
    final PSSchema aSchema = new PSReader (ReadableResourceString.utf8 (sSchematron)).readSchema ();
    try
    {
      PureXsltStylesheetGenerator.generate (aSchema);
      fail ();
    }
    catch (final IllegalArgumentException ex)
    {
      assertTrue (ex.getMessage (), ex.getMessage ().contains ("pattern 'p1'"));
      assertTrue (ex.getMessage (), ex.getMessage ().contains ("pattern 'p2'"));
    }
    assertFalse (SchematronResourcePureXslt.builder (ReadableResourceString.utf8 (sSchematron))
                                           .build ()
                                           .isValidSchematron ());
  }
}
