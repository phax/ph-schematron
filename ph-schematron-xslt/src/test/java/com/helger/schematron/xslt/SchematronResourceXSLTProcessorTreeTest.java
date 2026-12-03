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
import static org.junit.Assert.assertNotNull;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;

import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.annotation.Nonempty;
import com.helger.base.wrapper.Wrapper;
import com.helger.io.resource.inmemory.ReadableResourceString;
import com.helger.schematron.api.telemetry.ISchematronTemplateTelemetry;
import com.helger.schematron.api.xslt.SchematronXSLTValidator;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.api.xslt.processor.SchematronXsltProcessorRegistry;
import com.helger.schematron.svrl.SVRLHelper;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;
import com.helger.xml.serialize.read.DOMReader;

/**
 * Checks that a DOM document passed for validation is handed to the XSLT processor of the class
 * path (Saxon or phoxtrot, one per surefire execution) in its own tree model and not as a DOM.
 *
 * @author Philip Helger
 */
public final class SchematronResourceXSLTProcessorTreeTest
{
  /**
   * Delegates to the XSLT processor of the class path and remembers the source that is really
   * passed to the validation transformer.
   */
  private static final class RecordingXsltProcessor implements ISchematronXsltProcessor
  {
    private final ISchematronXsltProcessor m_aDelegate = SchematronXsltProcessorRegistry.getDefaultProcessor ();
    private final Wrapper <Source> m_aLastEffectiveSource = new Wrapper <> ();

    @NonNull
    @Nonempty
    public String getID ()
    {
      return m_aDelegate.getID ();
    }

    @NonNull
    public TransformerFactory getDefaultTransformerFactory ()
    {
      return m_aDelegate.getDefaultTransformerFactory ();
    }

    @NonNull
    public TransformerFactory createTransformerFactory (final boolean bEnableTracing)
    {
      return m_aDelegate.createTransformerFactory (bEnableTracing);
    }

    @NonNull
    public Source createSourceForInternalDocument (@NonNull final Document aDoc, @Nullable final String sBaseUri)
    {
      return m_aDelegate.createSourceForInternalDocument (aDoc, sBaseUri);
    }

    @NonNull
    public Source getEffectiveSource (@NonNull final Source aSource,
                                      @NonNull final Transformer aTransformer) throws TransformerException
    {
      final Source ret = m_aDelegate.getEffectiveSource (aSource, aTransformer);
      m_aLastEffectiveSource.set (ret);
      return ret;
    }

    public void installTemplateTelemetry (@NonNull final Transformer aTransformer,
                                          @NonNull final ISchematronTemplateTelemetry aTelemetry)
    {
      m_aDelegate.installTemplateTelemetry (aTransformer, aTelemetry);
    }

    @Override
    public boolean isAllLocationFunctionsAvailable ()
    {
      return m_aDelegate.isAllLocationFunctionsAvailable ();
    }

    public void setCurrentDateTime (@NonNull final Transformer aTransformer,
                                    @NonNull final OffsetDateTime aValue) throws TransformerException
    {
      m_aDelegate.setCurrentDateTime (aTransformer, aValue);
    }

    @NonNull
    Source getAndResetLastEffectiveSource ()
    {
      final Source ret = m_aLastEffectiveSource.get ();
      assertNotNull ("No validation happened", ret);
      m_aLastEffectiveSource.set (null);
      return ret;
    }
  }

  private static final String XSLT = """
      <xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
          xmlns:svrl="http://purl.oclc.org/dsdl/svrl">
        <xsl:template match="/">
          <svrl:schematron-output>
            <xsl:for-each select="root/item">
              <svrl:failed-assert test="false()" location="/root/item">
                <svrl:text><xsl:value-of select="."/></svrl:text>
              </svrl:failed-assert>
            </xsl:for-each>
          </svrl:schematron-output>
        </xsl:template>
      </xsl:stylesheet>
      """;
  private static final String XML = "<root><item>a</item><item>b</item></root>";

  private static void _assertProcessorTree (@NonNull final RecordingXsltProcessor aProcessor)
  {
    final Source aSource = aProcessor.getAndResetLastEffectiveSource ();
    // Saxon gets its native tree (a NodeInfo), phoxtrot an XdmSource - none gets a DOM
    assertFalse ("Got a DOM source for " + aProcessor.getID () + ": " + aSource.getClass ().getName (),
                 aSource instanceof DOMSource);
  }

  @Test
  public void testDomDocument () throws Exception
  {
    final RecordingXsltProcessor aProcessor = new RecordingXsltProcessor ();
    final SchematronResourceXSLT aResource = SchematronResourceXSLT.builderFromString (XSLT)
                                                                   .xsltProcessor (aProcessor)
                                                                   .validateSVRL (false)
                                                                   .build ();
    final Document aDoc = DOMReader.readXMLDOM (XML);

    final SchematronOutputType aSVRL = aResource.applySchematronValidationToSVRL (aDoc, null);
    assertEquals (2, SVRLHelper.getAllFailedAssertions (aSVRL).size ());
    _assertProcessorTree (aProcessor);

    assertNotNull (aResource.applySchematronValidationToSVRL (aDoc, "https://example.org/input.xml"));
    _assertProcessorTree (aProcessor);

    assertNotNull (aResource.applySchematronValidation (aDoc, null));
    _assertProcessorTree (aProcessor);

    assertFalse (aResource.getSchematronValidity (aDoc, null).isValid ());
    _assertProcessorTree (aProcessor);

    assertNotNull (SchematronXSLTValidator.applyToSVRL (aResource.getXSLTProvider (),
                                                        SchematronXSLTValidator.createSourceForNode (aResource.getXSLTProvider (),
                                                                                                     aDoc,
                                                                                                     null),
                                                        null,
                                                        null,
                                                        null,
                                                        false,
                                                        null,
                                                        null));
    _assertProcessorTree (aProcessor);

    // The document is parsed internally
    assertNotNull (aResource.applySchematronValidationToSVRL (new ReadableResourceString (XML,
                                                                                          StandardCharsets.UTF_8)));
    _assertProcessorTree (aProcessor);
  }
}
