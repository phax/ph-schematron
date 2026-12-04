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
package com.helger.schematron.purexslt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;

import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.io.resource.IReadableResource;
import com.helger.io.resource.inmemory.ReadableResourceString;
import com.helger.schematron.EXsltVersion;
import com.helger.schematron.SchematronException;
import com.helger.schematron.api.telemetry.ISchematronTemplateTelemetry;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.api.xslt.processor.SchematronXsltProcessorRegistry;
import com.helger.schematron.errorhandler.CollectingPSErrorHandler;

/**
 * Test class for the check of {@link SchematronResourcePureXslt} and {@link SchematronPureXsltConfig}
 * that the XSLT processor supports the XSLT version of the generated stylesheet.
 *
 * @author Philip Helger
 */
public final class SchematronResourcePureXsltXsltVersionTest
{
  /**
   * The XSLT processor on the class path, but claiming to support at most XSLT 2.0.
   */
  private static final class MaxXslt20Processor implements ISchematronXsltProcessor
  {
    private final ISchematronXsltProcessor m_aDelegate = SchematronXsltProcessorRegistry.getDefaultProcessor ();

    @NonNull
    public String getID ()
    {
      return "max20-" + m_aDelegate.getID ();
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
      return m_aDelegate.getEffectiveSource (aSource, aTransformer);
    }

    public void installTemplateTelemetry (@NonNull final Transformer aTransformer,
                                          @NonNull final ISchematronTemplateTelemetry aTelemetry)
    {
      m_aDelegate.installTemplateTelemetry (aTransformer, aTelemetry);
    }

    public boolean isAllLocationFunctionsAvailable ()
    {
      return m_aDelegate.isAllLocationFunctionsAvailable ();
    }

    public void setCurrentDateTime (@NonNull final Transformer aTransformer,
                                    @NonNull final OffsetDateTime aValue) throws TransformerException
    {
      m_aDelegate.setCurrentDateTime (aTransformer, aValue);
    }

    @Override
    @NonNull
    public EXsltVersion getMaxSupportedXsltVersion ()
    {
      return EXsltVersion.XSLT_2_0;
    }
  }

  private static final IReadableResource SCHEMATRON = new ReadableResourceString ("version.sch",
                                                                                  """
                                                                                      <?xml version='1.0' encoding='UTF-8'?>
                                                                                      <iso:schema xmlns:iso='http://purl.oclc.org/dsdl/schematron'>
                                                                                        <iso:pattern>
                                                                                          <iso:rule context='/root'>
                                                                                            <iso:assert test='item'>at least one item expected</iso:assert>
                                                                                          </iso:rule>
                                                                                        </iso:pattern>
                                                                                      </iso:schema>""",
                                                                                  StandardCharsets.UTF_8);

  @NonNull
  private static SchematronResourcePureXslt _createResource (@NonNull final EXsltVersion eVersion,
                                                             final boolean bUseCache,
                                                             @NonNull final CollectingPSErrorHandler aErrorHandler)
  {
    return SchematronResourcePureXslt.builder (SCHEMATRON)
                                     .xsltVersion (eVersion)
                                     .xsltProcessor (new MaxXslt20Processor ())
                                     .errorHandler (aErrorHandler)
                                     .useCache (bUseCache)
                                     .build ();
  }

  @Test
  public void testResource ()
  {
    for (final boolean bUseCache : new boolean [] { true, false })
    {
      for (final EXsltVersion eVersion : new EXsltVersion [] { EXsltVersion.XSLT_1_0, EXsltVersion.XSLT_2_0 })
      {
        final CollectingPSErrorHandler aErrorHandler = new CollectingPSErrorHandler ();
        assertTrue (eVersion.getID (), _createResource (eVersion, bUseCache, aErrorHandler).isValidSchematron ());
        assertTrue (aErrorHandler.getAllErrors ().toString (), aErrorHandler.isEmpty ());
      }

      final CollectingPSErrorHandler aErrorHandler = new CollectingPSErrorHandler ();
      assertFalse (_createResource (EXsltVersion.XSLT_3_0, bUseCache, aErrorHandler).isValidSchematron ());
      assertEquals (1, aErrorHandler.getAllErrors ().size ());
      assertTrue (aErrorHandler.getAllErrors ().getFirstOrNull ().getErrorText (null).contains ("supports at most XSLT 2.0"));
    }
  }

  @Test
  public void testConfig ()
  {
    final CollectingPSErrorHandler aErrorHandler = new CollectingPSErrorHandler ();
    try
    {
      SchematronPureXsltConfig.builder (SCHEMATRON)
                              .xsltVersion (EXsltVersion.XSLT_3_0)
                              .xsltProcessor (new MaxXslt20Processor ())
                              .errorHandler (aErrorHandler)
                              .build ()
                              .compile ();
      fail ();
    }
    catch (final SchematronException ex)
    {
      // expected
      assertTrue (ex.getMessage (), ex.getMessage ().contains ("supports at most XSLT 2.0"));
    }
    assertEquals (1, aErrorHandler.getAllErrors ().size ());
  }
}
