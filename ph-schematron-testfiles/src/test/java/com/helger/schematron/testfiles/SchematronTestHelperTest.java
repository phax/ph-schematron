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
package com.helger.schematron.testfiles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.helger.io.resource.IReadableResource;

/**
 * Unit test class for class {@link SchematronTestHelper}.
 *
 * @author Philip Helger
 */
public final class SchematronTestHelperTest
{
  @Test
  public void testInit ()
  {
    // Ensure SchematronTestHelper static init works
    SchematronTestHelper.getAllValidSchematronFiles ();
    SchematronTestHelper.getAllInvalidSchematronFiles ();
    SchematronTestHelper.getAllValidXMLFiles ();
    SchematronTestHelper.getAllInvalidXMLFiles ();
    SchematronTestHelper.getAllValidSVRLFiles ();
    SchematronTestHelper.getAllInvalidSVRLFiles ();
  }

  @Test
  public void testSchXsltXslt1Copies ()
  {
    // The copies exist and are a subset of the originals with the same relative paths
    final var aOrigPaths = SchematronTestHelper.getAllValidSchematronFiles ().getAllMapped (IReadableResource::getPath);
    final var aCopies = SchematronTestHelper.getAllValidSchematronXslt1Files ();
    assertEquals (69, aCopies.size ());
    for (final IReadableResource aCopy : aCopies)
    {
      assertTrue (aCopy.getPath (), aCopy.exists ());
      assertTrue (aCopy.getPath (),
                  aOrigPaths.contains (aCopy.getPath ().replace ("external/schxslt-xslt1/", "external/")));
    }
  }
}
