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
package com.helger.schematron.schxslt2.xslt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;
import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.io.resource.IReadableResource;
import com.helger.io.resource.inmemory.ReadableResourceString;
import com.helger.schematron.svrl.CSVRL;
import com.helger.xml.serialize.read.DOMReader;

/**
 * Test the phase selection of class {@link SchematronResourceSchXslt2}.
 *
 * @author Philip Helger
 */
public final class SchematronResourceSchXslt2PhaseTest
{
  // Phase "failing" activates a pattern with an assertion that always fails, phase "passing" one
  // that always passes. Without a phase, all patterns are active.
  private static final IReadableResource SCH = new ReadableResourceString ("phases.sch",
                                                                           "<schema xmlns='http://purl.oclc.org/dsdl/schematron' queryBinding='xslt2'>" +
                                                                                         "<phase id='failing'><active pattern='pf' /></phase>" +
                                                                                         "<phase id='passing'><active pattern='pp' /></phase>" +
                                                                                         "<pattern id='pf'><rule context='/root'><assert test='false()'>fails</assert></rule></pattern>" +
                                                                                         "<pattern id='pp'><rule context='/root'><assert test='true()'>passes</assert></rule></pattern>" +
                                                                                         "</schema>",
                                                                           StandardCharsets.UTF_8);

  private static int _getFailureCount (@Nullable final String sPhase) throws Exception
  {
    final SchematronResourceSchXslt2 aRes = SchematronResourceSchXslt2.builder (SCH)
                                                                      .phase (sPhase)
                                                                      .useCache (false)
                                                                      .build ();
    // Count in the SVRL document, as the SVRL XML Schema of v10 does not know all SchXslt2 extensions
    final Document aSVRL = aRes.applySchematronValidation (DOMReader.readXMLDOM ("<root />"), null);
    assertNotNull (aSVRL);
    return aSVRL.getElementsByTagNameNS (CSVRL.SVRL_NAMESPACE_URI, "failed-assert").getLength ();
  }

  @Test
  public void testPhase () throws Exception
  {
    assertEquals (1, _getFailureCount (null));
    assertEquals (1, _getFailureCount ("failing"));
    assertEquals (0, _getFailureCount ("passing"));
  }
}
