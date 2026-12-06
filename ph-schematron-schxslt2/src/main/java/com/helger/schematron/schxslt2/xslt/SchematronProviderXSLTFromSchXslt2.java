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
package com.helger.schematron.schxslt2.xslt;

import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import javax.xml.transform.ErrorListener;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.URIResolver;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.concurrent.SimpleLock;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.timing.StopWatch;
import com.helger.collection.commons.CommonsConcurrentHashMap;
import com.helger.collection.commons.ICommonsMap;
import com.helger.collection.commons.ICommonsOrderedMap;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.SchematronDebug;
import com.helger.schematron.SchematronInterruptedException;
import com.helger.schematron.api.xslt.ISchematronXSLTBasedProvider;
import com.helger.schematron.api.xslt.SchematronXSLTBaseURL;
import com.helger.schematron.api.xslt.SerializedXSLTDocument;
import com.helger.schematron.api.xslt.TransformerFactoryLocks;
import com.helger.schematron.api.xslt.XsltStylesheetVersionHelper;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.api.xslt.processor.SchematronXsltProcessorRegistry;
import com.helger.xml.XMLFactory;
import com.helger.xml.transform.LoggingTransformErrorListener;
import com.helger.xml.transform.TransformSourceFactory;
import com.helger.xml.transform.XMLTransformerFactory;

/**
 * The XSLT preprocessor used to convert a Schematron XML document (SCH) into an XSLT document. This
 * implementation uses JAXP with the configured XSLT processor (see {@link ISchematronXsltProcessor}).
 *
 * @author Philip Helger
 */
@NotThreadSafe
public class SchematronProviderXSLTFromSchXslt2 implements ISchematronXSLTBasedProvider
{
  private static final Logger LOGGER = LoggerFactory.getLogger (SchematronProviderXSLTFromSchXslt2.class);

  /**
   * The class path to the XSLT to be applied.
   */
  public static final String TRANSPILE_PATH = "/content/transpile.xsl";

  /**
   * The name of the SchXslt2 transpiler parameter that selects the Schematron phase, in Clark
   * notation.
   *
   * @since 11.1.0
   */
  public static final String PARAMETER_PHASE = "{http://dmaus.name/ns/2023/schxslt}phase";

  // The compiled transpile stylesheet per XSLT processor ID
  private static final ICommonsMap <String, Templates> TRANSPILE_TEMPLATES = new CommonsConcurrentHashMap <> ();

  private final SchematronSchXslt2Config m_aConfig;
  // The generated XSLT is kept serialised, because the DOM is much bigger and only needed for debugging
  private SerializedXSLTDocument m_aSchematronXSLT;
  private Templates m_aSchematronXSLTTemplates;

  /**
   * Ensure that all XSLT templates for converting Schematron to XSLT are cached. That may be called
   * on application startup, otherwise it is done lazily on demand.
   */
  public static void cacheXSLTTemplate ()
  {
    cacheXSLTTemplate (SchematronXsltProcessorRegistry.getDefaultProcessor ());
  }

  /**
   * Ensure that the XSLT template for converting Schematron to XSLT is cached for the provided XSLT
   * processor. That may be called on application startup, otherwise it is done lazily on demand.
   *
   * @param aXsltProcessor
   *        The XSLT processor to compile the template with. May not be <code>null</code>.
   * @since 11.0.0
   */
  public static void cacheXSLTTemplate (@NonNull final ISchematronXsltProcessor aXsltProcessor)
  {
    ValueEnforcer.notNull (aXsltProcessor, "XsltProcessor");
    final String sXsltProcessorID = aXsltProcessor.getID ();
    final TransformerFactory aTF = aXsltProcessor.getDefaultTransformerFactory ();
    final ClassLoader aCL = SchematronProviderXSLTFromSchXslt2.class.getClassLoader ();

    // prepare all steps
    if (!TRANSPILE_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 1
      SchematronDebug.getDebugLogger ().info ("Creating SchXslt2 template");
      final Templates aTemplate = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (TRANSPILE_PATH, aCL));
      if (aTemplate == null)
        throw new IllegalStateException ("Failed to compile '" + TRANSPILE_PATH + "'");
      TRANSPILE_TEMPLATES.put (sXsltProcessorID, aTemplate);
      SchematronDebug.getDebugLogger ().info ("Finished creating SchXslt2 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after creating SchXslt2 template");
    }
  }

  /**
   * Apply error-listener + URI-resolver from the config to the transpile {@link Transformer}, copy
   * across all configured XSLT parameters, and inject the Schematron phase (as
   * {@link #PARAMETER_PHASE}) and <code>langCode</code> parameters.
   */
  private static void _applyConfigToTransformer (@NonNull final SchematronSchXslt2Config aConfig,
                                                 @NonNull final Transformer aTransformer)
  {
    final ErrorListener aErrorListener = aConfig.getErrorListener ();
    aTransformer.setErrorListener (aErrorListener != null ? aErrorListener
                                                          : new LoggingTransformErrorListener (Locale.US));

    final URIResolver aURIResolver = aConfig.getURIResolver ();
    if (aURIResolver != null)
      aTransformer.setURIResolver (aURIResolver);

    final ICommonsOrderedMap <String, Object> aParameters = aConfig.getParameters ();
    for (final Map.Entry <String, Object> aEntry : aParameters.entrySet ())
      aTransformer.setParameter (aEntry.getKey (), aEntry.getValue ());

    // Set the Schematron parameters last so they cannot be overwritten by a custom parameter.
    final String sPhase = aConfig.getPhase ();
    if (sPhase != null)
      aTransformer.setParameter (PARAMETER_PHASE, sPhase);
    final String sLanguageCode = aConfig.getLanguageCode ();
    if (sLanguageCode != null)
      aTransformer.setParameter ("langCode", sLanguageCode);
  }

  @NonNull
  public static Document createSchematronXSLT (@NonNull final SchematronSchXslt2Config aConfig) throws TransformerException
  {
    ValueEnforcer.notNull (aConfig, "Config");

    if (Thread.interrupted ())
      throw new SchematronInterruptedException ("before XSLT starts");

    // On the first call, initializes the template
    final ISchematronXsltProcessor aXsltProcessor = aConfig.getXsltProcessor ();
    cacheXSLTTemplate (aXsltProcessor);
    final String sXsltProcessorID = aXsltProcessor.getID ();

    final IReadableResource aSchematronResource = aConfig.getResource ();

    final StreamSource aSrc1;
    final Document aResult1Doc = XMLFactory.newDocument ();
    {
      final StopWatch aSW = StopWatch.createdStarted ();
      final DOMResult aResult1 = new DOMResult (aResult1Doc);
      final Transformer aTransformer = TRANSPILE_TEMPLATES.get (sXsltProcessorID).newTransformer ();
      _applyConfigToTransformer (aConfig, aTransformer);
      aSrc1 = TransformSourceFactory.create (aSchematronResource);

      SchematronDebug.getDebugLogger ().info (() -> "Now applying SchXslt2 XSLT on " + aSchematronResource);
      aTransformer.transform (aSrc1, aResult1);
      aSW.stop ();
      SchematronDebug.getDebugLogger ()
                     .info (() -> "Finished applying SchXslt2 XSLT on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("After applying SchXslt2 XSLT on XML");
    }

    return aResult1Doc;
  }

  /**
   * Constructor.
   *
   * @param aConfig
   *        The compilation config. May not be <code>null</code>.
   * @throws SchematronInterruptedException
   *         If Schematron compilation was interrupted
   */
  public SchematronProviderXSLTFromSchXslt2 (@NonNull final SchematronSchXslt2Config aConfig)
  {
    ValueEnforcer.notNull (aConfig, "Config");
    m_aConfig = aConfig;
  }

  /**
   * This call does the main Schematron to XSLT conversion. This method may only be called once per
   * instance.
   */
  public void convertSchematronToXSLT ()
  {
    if (m_aSchematronXSLT != null)
      throw new IllegalStateException ("The conversion from Schematron to XSLT already happened");

    final IReadableResource aSchematronResource = m_aConfig.getResource ();
    try
    {
      // Save the underlying XSLT document in serialised form
      final Document aSchematronXSLTDoc = createSchematronXSLT (m_aConfig);
      m_aSchematronXSLT = SerializedXSLTDocument.create (aSchematronXSLTDoc);

      // compile XSLT
      // When telemetry is enabled, the final stylesheet must be compiled with tracing
      // so that per-template events fire at execution time.
      final ISchematronXsltProcessor aXsltProcessor = m_aConfig.getXsltProcessor ();
      // The created XSLT must be of a version the XSLT processor supports
      if (!XsltStylesheetVersionHelper.checkXsltProcessorSupport (aSchematronXSLTDoc,
                                                                  aSchematronResource.getResourceID (),
                                                                  aXsltProcessor,
                                                                  m_aConfig.getErrorListener ()))
        return;
      final TransformerFactory aTF = m_aConfig.isTracingEnabled () ? aXsltProcessor.createTransformerFactory (true)
                                                                   : aXsltProcessor.getDefaultTransformerFactory ();

      // The default factory is shared: configuring it and compiling must not interleave with other
      // compilations that run in parallel
      final SimpleLock aTFLock = TransformerFactoryLocks.getLock (aTF);
      aTFLock.lock ();
      try
      {
        // Apply error listener + URI resolver to the final-compile factory
        final ErrorListener aErrorListener = m_aConfig.getErrorListener ();
        aTF.setErrorListener (aErrorListener != null ? aErrorListener : new LoggingTransformErrorListener (Locale.US));

        final URIResolver aURIResolver = m_aConfig.getURIResolver ();
        if (aURIResolver != null)
          aTF.setURIResolver (aURIResolver);

        // Hand the factory to the caller-supplied customizer last so it can register Saxon
        // extension functions (or any other tweak) just before the validation stylesheet compiles.
        final Consumer <TransformerFactory> aTFCustomizer = m_aConfig.getTransformerFactoryCustomizer ();
        if (aTFCustomizer != null)
          aTFCustomizer.accept (aTF);

        // The system ID of the Schematron is the static base URI of the created XSLT, so that relative
        // URIs (e.g. in "document()") resolve relative to the Schematron (#208)
        final String sSystemID = SchematronXSLTBaseURL.findSystemID (aSchematronResource);
        m_aSchematronXSLTTemplates = XMLTransformerFactory.newTemplates (aTF,
                                                                         new DOMSource (aSchematronXSLTDoc, sSystemID));
      }
      finally
      {
        aTFLock.unlock ();
      }

      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("Finished creating XSLT Template on " + aSchematronResource);
    }
    catch (final SchematronInterruptedException ex)
    {
      throw ex;
    }
    catch (final Exception ex)
    {
      LOGGER.error ("SchXslt2 preprocessor error", ex);
    }

    if (Thread.interrupted ())
      throw new SchematronInterruptedException ("after SchXslt2 XSLT template was created");
  }

  @NonNull
  public IReadableResource getSchematronResource ()
  {
    return m_aConfig.getResource ();
  }

  @NonNull
  public ISchematronXsltProcessor getXsltProcessor ()
  {
    return m_aConfig.getXsltProcessor ();
  }

  public boolean isValidSchematron ()
  {
    return m_aSchematronXSLTTemplates != null;
  }

  /**
   * {@inheritDoc}<br>
   * The XSLT is kept in serialised form and only parsed again on the first call, because it is not
   * needed for validation.
   */
  @Nullable
  public Document getXSLTDocument ()
  {
    return m_aSchematronXSLT == null ? null : m_aSchematronXSLT.getDocument ();
  }

  @Nullable
  public Transformer getXSLTTransformer () throws TransformerConfigurationException
  {
    return m_aSchematronXSLTTemplates == null ? null : m_aSchematronXSLTTemplates.newTransformer ();
  }
}
