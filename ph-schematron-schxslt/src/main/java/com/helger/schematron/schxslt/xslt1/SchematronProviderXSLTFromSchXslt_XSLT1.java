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
package com.helger.schematron.schxslt.xslt1;

import java.io.File;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import javax.xml.transform.ErrorListener;
import javax.xml.transform.Source;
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
import com.helger.io.file.FilenameHelper;
import com.helger.io.file.SimpleFileIO;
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
import com.helger.xml.serialize.write.XMLWriter;
import com.helger.xml.serialize.write.XMLWriterSettings;
import com.helger.xml.transform.LoggingTransformErrorListener;
import com.helger.xml.transform.TransformSourceFactory;
import com.helger.xml.transform.XMLTransformerFactory;

/**
 * The XSLT preprocessor used to convert a Schematron XML document (SCH) with the <code>xslt</code>
 * query binding into an XSLT 1.0 document, using the XSLT 1.0 stylesheets of SchXslt 1.x. This
 * implementation uses JAXP with the configured XSLT processor (see {@link ISchematronXsltProcessor}).
 *
 * @author Philip Helger
 * @since 11.1.0
 */
@NotThreadSafe
public class SchematronProviderXSLTFromSchXslt_XSLT1 implements ISchematronXSLTBasedProvider
{
  private static final Logger LOGGER = LoggerFactory.getLogger (SchematronProviderXSLTFromSchXslt_XSLT1.class);

  /**
   * The classpath directory where the SchXslt XSLT 1.0 files reside.
   */
  public static final String SCHEMATRON_DIRECTORY_XSLT1 = "/xslt/1.0/";

  /**
   * The class path to first XSLT to be applied.
   */
  public static final String XSLT1_STEP1 = SCHEMATRON_DIRECTORY_XSLT1 + "include.xsl";

  /**
   * The class path to second XSLT to be applied.
   */
  public static final String XSLT1_STEP2 = SCHEMATRON_DIRECTORY_XSLT1 + "expand.xsl";

  /**
   * The class path to third and last XSLT to be applied.
   */
  public static final String XSLT1_STEP3 = SCHEMATRON_DIRECTORY_XSLT1 + "compile-for-svrl.xsl";

  // The compiled conversion steps per XSLT processor ID
  private static final ICommonsMap <String, Templates> STEP1_TEMPLATES = new CommonsConcurrentHashMap <> ();
  private static final ICommonsMap <String, Templates> STEP2_TEMPLATES = new CommonsConcurrentHashMap <> ();
  private static final ICommonsMap <String, Templates> STEP3_TEMPLATES = new CommonsConcurrentHashMap <> ();

  private final SchematronSchXslt_XSLT1Config m_aConfig;
  // The generated XSLT is kept serialised, because the DOM is much bigger and only needed for debugging
  private SerializedXSLTDocument m_aSchematronXSLT;
  private Templates m_aSchematronXSLTTemplates;

  /**
   * Ensure that all XSLT templates for converting Schematron to XSLT are cached. That may be called
   * on application startup, otherwise it is done lazily on demand.
   */
  public static void cacheXSLTTemplates ()
  {
    cacheXSLTTemplates (SchematronXsltProcessorRegistry.getDefaultProcessor ());
  }

  /**
   * Ensure that all XSLT templates for converting Schematron to XSLT are cached for the provided
   * XSLT processor. That may be called on application startup, otherwise it is done lazily on
   * demand.
   *
   * @param aXsltProcessor
   *        The XSLT processor to compile the templates with. May not be <code>null</code>.
   */
  public static void cacheXSLTTemplates (@NonNull final ISchematronXsltProcessor aXsltProcessor)
  {
    ValueEnforcer.notNull (aXsltProcessor, "XsltProcessor");
    final String sXsltProcessorID = aXsltProcessor.getID ();
    final TransformerFactory aTF = aXsltProcessor.getDefaultTransformerFactory ();
    final ClassLoader aCL = SchematronProviderXSLTFromSchXslt_XSLT1.class.getClassLoader ();

    // prepare all steps
    if (!STEP1_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 1
      SchematronDebug.getDebugLogger ().info ("Creating SchXslt step 1 template");
      final Templates aStep1 = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (XSLT1_STEP1, aCL));
      if (aStep1 == null)
        throw new IllegalStateException ("Failed to compile '" + XSLT1_STEP1 + "'");
      STEP1_TEMPLATES.put (sXsltProcessorID, aStep1);
      SchematronDebug.getDebugLogger ().info ("Finished creating XSLT step 1 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after cached XSLT step 1");
    }

    if (!STEP2_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 2
      SchematronDebug.getDebugLogger ().info ("Creating SchXslt step 2 template");
      final Templates aStep2 = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (XSLT1_STEP2, aCL));
      if (aStep2 == null)
        throw new IllegalStateException ("Failed to compile '" + XSLT1_STEP2 + "'");
      STEP2_TEMPLATES.put (sXsltProcessorID, aStep2);
      SchematronDebug.getDebugLogger ().info ("Finished creating XSLT step 2 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after cached XSLT step 2");
    }

    if (!STEP3_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 3
      SchematronDebug.getDebugLogger ().info ("Creating SchXslt step 3 template");
      final Templates aStep3 = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (XSLT1_STEP3, aCL));
      if (aStep3 == null)
        throw new IllegalStateException ("Failed to compile '" + XSLT1_STEP3 + "'");
      STEP3_TEMPLATES.put (sXsltProcessorID, aStep3);
      SchematronDebug.getDebugLogger ().info ("Finished creating XSLT step 3 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after cached XSLT step 3");
    }
  }

  /**
   * The parameter {@value SchematronSchXslt_XSLT1Config#PARAM_COMPILE_METADATA} is untyped in the
   * XSLT 1.0 stylesheet, so that every non-empty string (incl. <code>"false"</code>) would be
   * <code>true</code>. The XSLT 2.0 stylesheet declares it as <code>xs:boolean</code>. To have the
   * same behaviour, a string value is converted to a {@link Boolean} like an
   * <code>xs:boolean</code> cast.
   */
  @Nullable
  private static Object _getEffectiveParameterValue (@NonNull final String sName, @Nullable final Object aValue)
  {
    if (SchematronSchXslt_XSLT1Config.PARAM_COMPILE_METADATA.equals (sName) && aValue instanceof final String sValue)
    {
      final String sTrimmed = sValue.trim ();
      return Boolean.valueOf ("true".equals (sTrimmed) || "1".equals (sTrimmed));
    }
    return aValue;
  }

  /**
   * Apply error-listener + URI-resolver from the config to a per-step XSLT {@link Transformer},
   * copy across all configured XSLT parameters, and (on the final SCH&rarr;XSLT step) inject the
   * Schematron <code>phase</code> and <code>langCode</code> parameters.
   */
  private static void _applyConfigToTransformer (@NonNull final SchematronSchXslt_XSLT1Config aConfig,
                                                 final boolean bFinalStep,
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
      aTransformer.setParameter (aEntry.getKey (), _getEffectiveParameterValue (aEntry.getKey (), aEntry.getValue ()));

    if (bFinalStep)
    {
      // On the last step, set the Schematron parameters as the last action so they cannot be
      // overwritten by a custom parameter.
      final String sPhase = aConfig.getPhase ();
      if (sPhase != null)
        aTransformer.setParameter ("phase", sPhase);
      final String sLanguageCode = aConfig.getLanguageCode ();
      if (sLanguageCode != null)
        aTransformer.setParameter ("langCode", sLanguageCode);
    }
  }

  @NonNull
  public static Document createSchematronXSLT (@NonNull final SchematronSchXslt_XSLT1Config aConfig) throws TransformerException
  {
    ValueEnforcer.notNull (aConfig, "Config");

    if (Thread.interrupted ())
      throw new SchematronInterruptedException ("before XSLT starts");

    // On the first call, initializes the templates
    final ISchematronXsltProcessor aXsltProcessor = aConfig.getXsltProcessor ();
    cacheXSLTTemplates (aXsltProcessor);
    final String sXsltProcessorID = aXsltProcessor.getID ();

    final IReadableResource aSchematronResource = aConfig.getResource ();

    // perform step 1 (Schematron -> ResultStep1; "include")
    final StreamSource aSrc1;
    final Document aResult1Doc = XMLFactory.newDocument ();
    {
      final StopWatch aSW = StopWatch.createdStarted ();
      final DOMResult aResult1 = new DOMResult (aResult1Doc);
      final Transformer aTransformer1 = STEP1_TEMPLATES.get (sXsltProcessorID).newTransformer ();
      _applyConfigToTransformer (aConfig, false, aTransformer1);
      aSrc1 = TransformSourceFactory.create (aSchematronResource);

      SchematronDebug.getDebugLogger ().info (() -> "Now applying XSLT step 1 on " + aSchematronResource);
      aTransformer1.transform (aSrc1, aResult1);
      aSW.stop ();
      SchematronDebug.getDebugLogger ()
                     .info (() -> "Finished applying SchXslt step 1 on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after XSLT step 1");
    }

    // perform step 2 (ResultStep1 -> ResultStep2, "expand")
    final Document aResult2Doc = XMLFactory.newDocument ();
    {
      final StopWatch aSW = StopWatch.createdStarted ();
      final DOMResult aResult2 = new DOMResult (aResult2Doc);
      final Transformer aTransformer2 = STEP2_TEMPLATES.get (sXsltProcessorID).newTransformer ();
      _applyConfigToTransformer (aConfig, false, aTransformer2);
      // SystemId is required for "base-uri(.)" to work. The document is internal, so the processor may convert it
      // into its own tree model, which is much faster than navigating the DOM
      final Source aInternalSrc2 = aXsltProcessor.createSourceForInternalDocument (aResult1Doc,
                                                                                    aSrc1.getSystemId ());
      final Source aSrc2 = aXsltProcessor.getEffectiveSource (aInternalSrc2, aTransformer2);

      SchematronDebug.getDebugLogger ().info (() -> "Now applying XSLT step 2 on " + aSchematronResource);
      aTransformer2.transform (aSrc2, aResult2);
      aSW.stop ();
      SchematronDebug.getDebugLogger ()
                     .info (() -> "Finished applying SchXslt step 2 on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (SchematronDebug.isSaveIntermediateXSLTFiles ())
      {
        final String sXML = XMLWriter.getNodeAsString (aResult2Doc);
        final File aIntermediateFile = new File (SchematronDebug.getIntermediateMinifiedSCHFolder (),
                                                 FilenameHelper.getWithoutPath (aSchematronResource.getPath ()) +
                                                                                                      ".min-xslt.sch");

        SchematronDebug.getDebugLogger ()
                       .info (() -> "Storing intermediate XSLT file to '" + aIntermediateFile.getAbsolutePath () + "'");

        if (SimpleFileIO.writeFile (aIntermediateFile, sXML, XMLWriterSettings.DEFAULT_XML_CHARSET_OBJ).isSuccess ())
          LOGGER.info ("Successfully wrote intermediate XSLT file '" + aIntermediateFile.getAbsolutePath () + "'");
        else
          LOGGER.error ("Failed to wrote intermediate XSLT file '" + aIntermediateFile.getAbsolutePath () + "'");
      }

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after XSLT step 2");
    }

    // perform step 3 (ResultStep2 -> ResultStep3XSL; "compile-for-svrl")
    final Document aResult3Doc = XMLFactory.newDocument ();
    {
      final StopWatch aSW = StopWatch.createdStarted ();
      final DOMResult aResult3 = new DOMResult (aResult3Doc);
      final Transformer aTransformer3 = STEP3_TEMPLATES.get (sXsltProcessorID).newTransformer ();
      _applyConfigToTransformer (aConfig, true, aTransformer3);
      // SystemId is required for "base-uri(.)" to work. The document is internal, so the processor may convert it
      // into its own tree model, which is much faster than navigating the DOM
      final Source aInternalSrc3 = aXsltProcessor.createSourceForInternalDocument (aResult2Doc,
                                                                                    aSrc1.getSystemId ());
      final Source aSrc3 = aXsltProcessor.getEffectiveSource (aInternalSrc3, aTransformer3);

      SchematronDebug.getDebugLogger ().info (() -> "Now applying XSLT step 3 on " + aSchematronResource);
      aTransformer3.transform (aSrc3, aResult3);
      aSW.stop ();
      SchematronDebug.getDebugLogger ()
                     .info (() -> "Finished applying SchXslt step 3 on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (SchematronDebug.isSaveIntermediateXSLTFiles ())
      {
        final String sXML = XMLWriter.getNodeAsString (aResult3Doc);
        final File aIntermediateFile = new File (SchematronDebug.getIntermediateFinalXSLTFolder (),
                                                 FilenameHelper.getWithoutPath (aSchematronResource.getPath ()) +
                                                                                                    ".xslt");

        SchematronDebug.getDebugLogger ()
                       .info (() -> "Storing intermediate XSLT file to '" + aIntermediateFile.getAbsolutePath () + "'");

        if (SimpleFileIO.writeFile (aIntermediateFile, sXML, XMLWriterSettings.DEFAULT_XML_CHARSET_OBJ).isSuccess ())
          LOGGER.info ("Successfully wrote intermediate XSLT file '" + aIntermediateFile.getAbsolutePath () + "'");
        else
          LOGGER.error ("Failed to wrote intermediate XSLT file '" + aIntermediateFile.getAbsolutePath () + "'");
      }

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after XSLT step 3");
    }

    return aResult3Doc;
  }

  /**
   * Constructor.
   *
   * @param aConfig
   *        The compilation config. May not be <code>null</code>.
   * @throws SchematronInterruptedException
   *         If Schematron compilation was interrupted
   */
  public SchematronProviderXSLTFromSchXslt_XSLT1 (@NonNull final SchematronSchXslt_XSLT1Config aConfig)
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

      // compile result of step 3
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
      LOGGER.error ("SchXslt preprocessor error", ex);
    }

    if (Thread.interrupted ())
      throw new SchematronInterruptedException ("after XSLT template was created");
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
