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
package com.helger.schematron.schxslt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.schxslt.xslt1.SchematronResourceSchXslt_XSLT1;
import com.helger.schematron.svrl.SVRLHelper;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;
import com.helger.schematron.testfiles.SchematronTestHelper;

/**
 * Test class for class {@link SchematronResourceSchXslt_XSLT1}.
 *
 * @author Philip Helger
 */
public final class SchematronResourceSchXslt_XSLT1Test
{
  private static final String DIR = "external/schxslt-xslt1/";
  private static final IReadableResource XML_VALID = new ClassPathResource (DIR + "order-valid.xml",
                                                                            SchematronTestHelper.getCL ());
  private static final IReadableResource XML_INVALID = new ClassPathResource (DIR + "order-invalid.xml",
                                                                              SchematronTestHelper.getCL ());

  private static SchematronResourceSchXslt_XSLT1.Builder _builder (final String sFilename)
  {
    return SchematronResourceSchXslt_XSLT1.builderFromClassPath (DIR + sFilename, SchematronTestHelper.getCL ());
  }

  @Test
  public void testQueryBindingXslt () throws Exception
  {
    final SchematronResourceSchXslt_XSLT1 aSCH = _builder ("order.sch").build ();
    assertTrue (aSCH.isValidSchematron ());

    // The created XSLT is an XSLT 1.0
    final Document aXslt = aSCH.getXSLTProvider ().getXSLTDocument ();
    assertNotNull (aXslt);
    assertEquals ("1.0", aXslt.getDocumentElement ().getAttribute ("version"));

    SchematronOutputType aSVRL = aSCH.applySchematronValidationToSVRL (XML_VALID);
    assertNotNull (aSVRL);
    assertEquals (0, SVRLHelper.getAllFailedAssertionsAndSuccessfulReports (aSVRL).size ());
    assertTrue (aSCH.getSchematronValidity (XML_VALID).isValid ());

    // Missing ID, currency, too many lines, an empty line and a line that is not positive
    aSVRL = aSCH.applySchematronValidationToSVRL (XML_INVALID);
    assertNotNull (aSVRL);
    assertEquals (5, SVRLHelper.getAllFailedAssertions (aSVRL).size ());
    assertEquals (0, SVRLHelper.getAllSuccessfulReports (aSVRL).size ());
    assertTrue (aSCH.getSchematronValidity (XML_INVALID).isInvalid ());
  }

  @Test
  public void testPhase () throws Exception
  {
    final SchematronResourceSchXslt_XSLT1 aSCH = _builder ("order.sch").phase ("lines-only").build ();
    assertTrue (aSCH.isValidSchematron ());

    // Only the pattern of the included file: too many lines and an empty line
    final SchematronOutputType aSVRL = aSCH.applySchematronValidationToSVRL (XML_INVALID);
    assertNotNull (aSVRL);
    assertEquals ("lines-only", aSVRL.getPhase ());
    assertEquals (2, SVRLHelper.getAllFailedAssertions (aSVRL).size ());

    // An undefined phase is rejected
    assertFalse (_builder ("order.sch").phase ("undefined").useCache (false).build ().isValidSchematron ());
  }

  @Test
  public void testNoQueryBinding () throws Exception
  {
    final SchematronResourceSchXslt_XSLT1 aSCH = _builder ("no-query-binding.sch").build ();
    assertTrue (aSCH.isValidSchematron ());
    assertTrue (aSCH.getSchematronValidity (XML_VALID).isValid ());
    assertTrue (aSCH.getSchematronValidity (XML_INVALID).isInvalid ());
  }

  @Test
  public void testQueryBindingXslt2IsRejected ()
  {
    assertFalse (_builder ("query-binding-xslt2.sch").useCache (false).build ().isValidSchematron ());
  }
}
