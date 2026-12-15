/*
 * Copyright (C) 2015-2026 Philip Helger (www.helger.com)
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
package com.helger.schematron.model;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.helger.schematron.errorhandler.CollectingPSErrorHandler;

/**
 * Test class for class {@link PSRule}.
 *
 * @author Philip Helger
 */
public final class PSRuleTest
{
  @Test
  public void testEmptyRuleIsValid ()
  {
    final PSRule aRule = new PSRule ();
    aRule.setContext ("/");

    final CollectingPSErrorHandler aErrorHandler = new CollectingPSErrorHandler ();
    assertTrue (aRule.isValid (aErrorHandler));
    assertTrue (aErrorHandler.isEmpty ());

    aRule.validateCompletely (aErrorHandler);
    assertTrue (aErrorHandler.isEmpty ());
  }
}
