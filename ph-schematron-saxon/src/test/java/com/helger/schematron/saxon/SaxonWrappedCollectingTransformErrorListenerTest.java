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
package com.helger.schematron.saxon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;

import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import com.helger.diagnostics.error.IError;
import com.helger.diagnostics.error.level.EErrorLevel;
import com.helger.diagnostics.error.list.ErrorList;
import com.helger.xml.transform.TransformError;

import net.sf.saxon.TransformerFactoryImpl;
import net.sf.saxon.trans.XPathException;

/**
 * Test class for class {@link SaxonWrappedCollectingTransformErrorListener}.
 *
 * @author Philip Helger
 */
public final class SaxonWrappedCollectingTransformErrorListenerTest
{
  @Test
  public void testRealSaxonWarning () throws Exception
  {
    final ErrorList aErrorList = new ErrorList ();
    final TransformerFactory aTF = new TransformerFactoryImpl ();
    aTF.setErrorListener (new SaxonWrappedCollectingTransformErrorListener (aErrorList));
    // A variable that is never used results in a Saxon warning
    aTF.newTemplates (new StreamSource (new StringReader ("<xsl:stylesheet version='2.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>" +
                                                          "<xsl:template match='/'><xsl:variable name='x' select='1'/></xsl:template>" +
                                                          "</xsl:stylesheet>")));
    assertEquals (1, aErrorList.size ());
    final IError aError = aErrorList.getFirstOrNull ();
    assertTrue (aError instanceof TransformError);
    assertSame (EErrorLevel.WARN, aError.getErrorLevel ());
    assertEquals ("SXWN9001", aError.getErrorID ());
    assertTrue (((TransformError) aError).getLinkedTransformerException () instanceof XPathException);
  }

  @Test
  public void testFallbackToDefaultErrorID () throws TransformerException
  {
    final ErrorList aErrorList = new ErrorList ();
    final SaxonWrappedCollectingTransformErrorListener aListener = new SaxonWrappedCollectingTransformErrorListener (aErrorList);
    aListener.warning (new TransformerException ("Not from Saxon"));
    aListener.error (new XPathException ("Saxon with error code", "XTDE0820"));
    assertEquals (TransformError.ERROR_ID_TRANSFORMATION_WARNING, aErrorList.get (0).getErrorID ());
    assertEquals ("XTDE0820", aErrorList.get (1).getErrorID ());
  }

  @Test
  public void testGetSaxonErrorCodeOrNull ()
  {
    assertNull (SaxonWrappedCollectingTransformErrorListener.getSaxonErrorCodeOrNull (null));
    assertNull (SaxonWrappedCollectingTransformErrorListener.getSaxonErrorCodeOrNull (new TransformerException ("x")));
    assertEquals ("XTDE0820",
                  SaxonWrappedCollectingTransformErrorListener.getSaxonErrorCodeOrNull (new XPathException ("x", "XTDE0820")));
  }
}
