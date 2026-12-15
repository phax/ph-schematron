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
package com.helger.schematron.sch;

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
import org.w3c.dom.Element;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.concurrent.SimpleLock;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.string.StringHelper;
import com.helger.base.timing.StopWatch;
import com.helger.collection.commons.CommonsConcurrentHashMap;
import com.helger.collection.commons.CommonsHashSet;
import com.helger.collection.commons.ICommonsMap;
import com.helger.collection.commons.ICommonsOrderedMap;
import com.helger.collection.commons.ICommonsSet;
import com.helger.io.file.FilenameHelper;
import com.helger.io.file.SimpleFileIO;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.CSchematron;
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
 * The XSLT preprocessor used to convert a Schematron XML document into an XSLT document. This
 * implementation uses JAXP with the configured XSLT processor (see {@link ISchematronXsltProcessor}).
 *
 * @author Philip Helger
 */
@NotThreadSafe
public class SchematronProviderXSLTFromSCH implements ISchematronXSLTBasedProvider
{
  private static final Logger LOGGER = LoggerFactory.getLogger (SchematronProviderXSLTFromSCH.class);

  /**
   * The classpath directory where the Schematron 2 XSLT files reside.
   */
  public static final String SCHEMATRON_DIRECTORY_XSLT2 = "external/schematron/20100710-xslt2/";

  /**
   * The class path to first XSLT to be applied.
   */
  public static final String XSLT2_STEP1 = SCHEMATRON_DIRECTORY_XSLT2 + "iso_dsdl_include.xsl";

  /**
   * The class path to second XSLT to be applied.
   */
  public static final String XSLT2_STEP2 = SCHEMATRON_DIRECTORY_XSLT2 + "iso_abstract_expand.xsl";

  /**
   * The class path to third and last XSLT to be applied.
   */
  public static final String XSLT2_STEP3 = SCHEMATRON_DIRECTORY_XSLT2 + "iso_svrl_for_xslt2.xsl";

  // The query bindings the ISO Schematron skeleton (iso_schematron_skeleton_for_saxon.xsl) has a
  // template for - every other one terminates the transformation
  private static final ICommonsSet <String> SUPPORTED_QUERY_BINDINGS = new CommonsHashSet <> ("xslt",
                                                                                               "xslt1",
                                                                                               "XSLT",
                                                                                               "XSLT1",
                                                                                               "xpath",
                                                                                               "exslt",
                                                                                               "xslt2",
                                                                                               "xpath2");

  // The compiled conversion steps per XSLT processor ID
  private static final ICommonsMap <String, Templates> STEP1_TEMPLATES = new CommonsConcurrentHashMap <> ();
  private static final ICommonsMap <String, Templates> STEP2_TEMPLATES = new CommonsConcurrentHashMap <> ();
  private static final ICommonsMap <String, Templates> STEP3_TEMPLATES = new CommonsConcurrentHashMap <> ();

  private final SchematronSCHConfig m_aConfig;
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
   * @since 11.0.0
   */
  public static void cacheXSLTTemplates (@NonNull final ISchematronXsltProcessor aXsltProcessor)
  {
    ValueEnforcer.notNull (aXsltProcessor, "XsltProcessor");
    final String sXsltProcessorID = aXsltProcessor.getID ();
    final TransformerFactory aTF = aXsltProcessor.getDefaultTransformerFactory ();
    final ClassLoader aCL = SchematronProviderXSLTFromSCH.class.getClassLoader ();

    // prepare all steps
    if (!STEP1_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 1
      SchematronDebug.getDebugLogger ().info ("Creating XSLT step 1 template");
      final Templates aStep1 = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (XSLT2_STEP1, aCL));
      if (aStep1 == null)
        throw new IllegalStateException ("Failed to compile '" + XSLT2_STEP1 + "'");
      STEP1_TEMPLATES.put (sXsltProcessorID, aStep1);
      SchematronDebug.getDebugLogger ().info ("Finished creating XSLT step 1 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after cached XSLT step 1");
    }

    if (!STEP2_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 2
      SchematronDebug.getDebugLogger ().info ("Creating XSLT step 2 template");
      final Templates aStep2 = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (XSLT2_STEP2, aCL));
      if (aStep2 == null)
        throw new IllegalStateException ("Failed to compile '" + XSLT2_STEP2 + "'");
      STEP2_TEMPLATES.put (sXsltProcessorID, aStep2);
      SchematronDebug.getDebugLogger ().info ("Finished creating XSLT step 2 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after cached XSLT step 2");
    }

    if (!STEP3_TEMPLATES.containsKey (sXsltProcessorID))
    {
      // Step 3
      SchematronDebug.getDebugLogger ().info ("Creating XSLT step 3 template");
      final Templates aStep3 = XMLTransformerFactory.newTemplates (aTF, new ClassPathResource (XSLT2_STEP3, aCL));
      if (aStep3 == null)
        throw new IllegalStateException ("Failed to compile '" + XSLT2_STEP3 + "'");
      STEP3_TEMPLATES.put (sXsltProcessorID, aStep3);
      SchematronDebug.getDebugLogger ().info ("Finished creating XSLT step 3 template");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after cached XSLT step 3");
    }
  }

  /**
   * Apply error-listener + URI-resolver from the config to a per-step XSLT {@link Transformer},
   * copy across all configured XSLT parameters, and (on the final SCH&rarr;XSLT step) inject the
   * Schematron <code>phase</code> and <code>langCode</code> parameters.
   */
  private static void _applyConfigToTransformer (@NonNull final SchematronSCHConfig aConfig,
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
      aTransformer.setParameter (aEntry.getKey (), aEntry.getValue ());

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

  /**
   * Check that the ISO Schematron skeleton supports the query binding of the Schematron, so that an
   * unsupported one gets a clear error message instead of the termination of the last XSLT step.
   *
   * @param aSchematronDoc
   *        The Schematron after including and expanding. May not be <code>null</code>.
   * @param sSchematronDisplayName
   *        The name of the Schematron for the error message. May not be <code>null</code>.
   * @throws TransformerException
   *         If the query binding is not supported
   */
  private static void _checkQueryBinding (@NonNull final Document aSchematronDoc,
                                          @NonNull final String sSchematronDisplayName) throws TransformerException
  {
    final Element eRoot = aSchematronDoc.getDocumentElement ();
    if (eRoot == null ||
        !CSchematron.NAMESPACE_SCHEMATRON.equals (eRoot.getNamespaceURI ()) ||
        !"schema".equals (eRoot.getLocalName ()) ||
        !eRoot.hasAttribute ("queryBinding"))
    {
      // No query binding is the same as "xslt"; anything else is left to the skeleton
      return;
    }

    final String sQueryBinding = eRoot.getAttribute ("queryBinding");
    if (SUPPORTED_QUERY_BINDINGS.contains (sQueryBinding))
      return;

    String sErrorMsg = "The ISO Schematron engine does not support the query binding '" +
                       sQueryBinding +
                       "' of the Schematron '" +
                       sSchematronDisplayName +
                       "'. Supported query bindings are 'xslt', 'xslt1', 'XSLT', 'XSLT1', 'xpath', 'exslt', 'xslt2' and 'xpath2'.";
    if ("xslt3".equals (sQueryBinding))
      sErrorMsg += " The ISO Schematron XSLTs are from 2010 and predate XSLT 3.0. Please use the SchXslt2 engine instead (engine ID 'schxslt2', class 'SchematronResourceSchXslt2' of the artifact 'ph-schematron-schxslt2').";
    throw new TransformerException (sErrorMsg);
  }

  @NonNull
  public static Document createSchematronXSLT (@NonNull final SchematronSCHConfig aConfig) throws TransformerException
  {
    ValueEnforcer.notNull (aConfig, "Config");

    if (Thread.interrupted ())
      throw new SchematronInterruptedException ("before XSLT starts");

    // On the first call, initializes the templates
    final ISchematronXsltProcessor aXsltProcessor = aConfig.getXsltProcessor ();
    cacheXSLTTemplates (aXsltProcessor);
    final String sXsltProcessorID = aXsltProcessor.getID ();

    final IReadableResource aSchematronResource = aConfig.getResource ();

    // perform step 1 (Schematron -> ResultStep1)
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
                     .info (() -> "Finished applying XSLT step 1 on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (Thread.interrupted ())
        throw new SchematronInterruptedException ("after XSLT step 1");
    }

    // perform step 2 (ResultStep1 -> ResultStep2)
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
                     .info (() -> "Finished applying XSLT step 2 on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (SchematronDebug.isSaveIntermediateXSLTFiles ())
      {
        final String sXML = XMLWriter.getNodeAsString (aResult2Doc);
        String sBasename = FilenameHelper.getWithoutPath (aSchematronResource.getPath ());
        if (StringHelper.isEmpty (sBasename))
          sBasename = "in-memory";
        final File aIntermediateFile = new File (SchematronDebug.getIntermediateMinifiedSCHFolder (),
                                                 sBasename + ".min-xslt.sch");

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

    // An unsupported query binding would only be detected by step 3
    _checkQueryBinding (aResult2Doc, aSchematronResource.getResourceID ());

    // perform step 3 (ResultStep2 -> ResultStep3XSL)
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
                     .info (() -> "Finished applying XSLT step 3 on " +
                                  aSchematronResource +
                                  " after " +
                                  aSW.getMillis () +
                                  "ms");

      if (SchematronDebug.isSaveIntermediateXSLTFiles ())
      {
        final String sXML = XMLWriter.getNodeAsString (aResult3Doc);
        String sBasename = FilenameHelper.getWithoutPath (aSchematronResource.getPath ());
        if (StringHelper.isEmpty (sBasename))
          sBasename = "in-memory";
        final File aIntermediateFile = new File (SchematronDebug.getIntermediateFinalXSLTFolder (),
                                                 sBasename + ".xslt");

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
   *         if Schematron validation was interrupted
   */
  protected SchematronProviderXSLTFromSCH (@NonNull final SchematronSCHConfig aConfig)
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
      LOGGER.error ("Schematron preprocessor error", ex);
    }

    if (Thread.interrupted ())
      throw new SchematronInterruptedException ("after XSLT template was created");
  }

  @NonNull
  public final IReadableResource getSchematronResource ()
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
  public final Document getXSLTDocument ()
  {
    return m_aSchematronXSLT == null ? null : m_aSchematronXSLT.getDocument ();
  }

  @Nullable
  public Transformer getXSLTTransformer () throws TransformerConfigurationException
  {
    return m_aSchematronXSLTTemplates == null ? null : m_aSchematronXSLTTemplates.newTransformer ();
  }
}
