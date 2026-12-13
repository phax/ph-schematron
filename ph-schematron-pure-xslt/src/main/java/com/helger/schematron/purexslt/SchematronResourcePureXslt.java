/*
 * Copyright (C) 2026 Philip Helger (www.helger.com)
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

import java.io.File;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;

import javax.xml.transform.ErrorListener;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.URIResolver;
import javax.xml.transform.sax.SAXResult;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.xml.sax.Attributes;
import org.xml.sax.EntityResolver;
import org.xml.sax.helpers.DefaultHandler;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.annotation.misc.ChangeNextMajorRelease;
import com.helger.base.CGlobal;
import com.helger.base.builder.IBuilder;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.functional.IThrowingSupplier;
import com.helger.base.state.EValidity;
import com.helger.base.timing.StopWatch;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.FileSystemResource;
import com.helger.io.resource.IReadableResource;
import com.helger.io.resource.URLResource;
import com.helger.io.resource.inmemory.ReadableResourceByteArray;
import com.helger.io.resource.inmemory.ReadableResourceInputStream;
import com.helger.schematron.AbstractSchematronResource;
import com.helger.schematron.EXsltVersion;
import com.helger.schematron.SchematronException;
import com.helger.schematron.api.telemetry.CSchematronTelemetry;
import com.helger.schematron.api.telemetry.SvrlTelemetryEmitter;
import com.helger.schematron.api.xslt.ISchematronXSLTBasedProvider;
import com.helger.schematron.api.xslt.SchematronXSLTBaseURL;
import com.helger.schematron.api.xslt.SchematronXSLTValidator;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;
import com.helger.schematron.api.xslt.processor.SchematronXsltProcessorRegistry;
import com.helger.schematron.errorhandler.IPSErrorHandler;
import com.helger.schematron.errorhandler.LoggingPSErrorHandler;
import com.helger.schematron.exchange.PSReader;
import com.helger.schematron.exchange.SchematronReadException;
import com.helger.schematron.model.PSSchema;
import com.helger.schematron.preprocess.PSPreprocessor;
import com.helger.schematron.purexslt.binding.PureXsltQueryBindingTransform;
import com.helger.schematron.purexslt.telemetry.PureXsltTelemetry;
import com.helger.schematron.purexslt.xslt.EPureXsltVersion;
import com.helger.schematron.purexslt.xslt.PureXsltStylesheetGenerator;
import com.helger.schematron.svrl.CSVRL;
import com.helger.schematron.svrl.SVRLMarshaller;
import com.helger.schematron.svrl.jaxb.FailedAssert;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;
import com.helger.telemetry.ETelemetrySpanKind;
import com.helger.telemetry.ITelemetrySpan;
import com.helger.telemetry.Telemetry;
import com.helger.xml.serialize.write.EXMLSerializeIndent;
import com.helger.xml.serialize.write.XMLWriter;
import com.helger.xml.serialize.write.XMLWriterSettings;
import com.helger.xml.transform.DefaultTransformURIResolver;
import com.helger.xml.transform.LoggingTransformErrorListener;

/**
 * A Schematron resource that generates an XSLT from the Schematron in Java and runs it on the
 * selected XSLT processor (Saxon or phoxtrot). Unlike {@code SchematronResourcePureXPath}, this
 * class is intended to support Schematron schemas that contain XSLT extensions (such as
 * {@code <xsl:function>} or {@code <xsl:include>}) by compiling and executing the schema as XSLT -
 * without going through the external ISO Schematron XSLT preprocessing chain that
 * {@code SchematronResourceSCH} uses.
 * <p>
 * <b>Supported scope:</b> {@code <sch:ns>}, {@code <sch:pattern>}, {@code <sch:rule>},
 * {@code <sch:assert>}, {@code <sch:report>}, {@code <sch:value-of>}, {@code <sch:name>},
 * {@code <sch:let>} at all four scopes, {@code <sch:phase>} / {@code <sch:active>},
 * {@code <sch:diagnostic>} references, abstract patterns with {@code is-a} parameter substitution,
 * {@code <sch:extends>} on rules and {@code <sch:include>} (the last three expanded by
 * {@link PSPreprocessor} before XSLT generation). XSLT extensions ({@code <xsl:function>},
 * {@code <xsl:include>}, {@code <xsl:key>}, ...) declared at schema level are passed through to the
 * generated stylesheet so the XSLT processor compiles them as-is. Rich text spans
 * ({@code <sch:emph>} / {@code <sch:dir>} / {@code <sch:span>}) and {@code <sch:property>}
 * references are not yet handled.
 *
 * @author Philip Helger
 * @since 10.0.0
 */
@NotThreadSafe
public class SchematronResourcePureXslt extends AbstractSchematronResource
{
  /**
   * A SAX handler that only checks whether the SVRL output contains a <code>failed-assert</code>
   * element directly below the root element - the elements that end up as {@link FailedAssert}
   * objects when the SVRL is read via JAXB.
   */
  private static final class FailedAssertDetector extends DefaultHandler
  {
    private int m_nDepth;
    private boolean m_bFailedAssert;

    @Override
    public void startElement (final String sURI,
                              final String sLocalName,
                              final String sQName,
                              final Attributes aAttributes)
    {
      m_nDepth++;
      if (m_nDepth == 2 && CSVRL.SVRL_NAMESPACE_URI.equals (sURI) && "failed-assert".equals (sLocalName))
        m_bFailedAssert = true;
    }

    @Override
    public void endElement (final String sURI, final String sLocalName, final String sQName)
    {
      m_nDepth--;
    }
  }

  private static final Logger LOGGER = LoggerFactory.getLogger (SchematronResourcePureXslt.class);

  public static final boolean DEFAULT_FORCE_CACHE_RESULT = false;

  private final String m_sPhase;
  private IPSErrorHandler m_aErrorHandler = new LoggingPSErrorHandler ();
  private final ISchematronXsltProcessor m_aXsltProcessor;
  private final URIResolver m_aURIResolver;
  // The URI resolver used for the validation: the custom one or one relative to the Schematron
  private final URIResolver m_aEffectiveURIResolver;
  private final ErrorListener m_aErrorListener;
  private EXsltVersion m_eXsltVersion = EXsltVersion.DEFAULT;
  private boolean m_bForceCacheResult = DEFAULT_FORCE_CACHE_RESULT;
  private final Clock m_aClock;
  // Status vars
  private PSSchema m_aSchema;
  private ISchematronXSLTBasedProvider m_aXSLTProvider;

  /**
   * Builder-based constructor. Applies all configurable state from the supplied {@link Builder} to
   * the newly-constructed resource. Invoked by {@link Builder#build()}.
   *
   * @param aBuilder
   *        The configured builder. May not be <code>null</code>.
   */
  protected SchematronResourcePureXslt (@NonNull final Builder aBuilder)
  {
    super (aBuilder.m_aResource,
           aBuilder.m_bUseCache,
           aBuilder.m_bLenient,
           aBuilder.m_bEntityResolverSet ? aBuilder.m_aEntityResolver : null,
           aBuilder.m_bUseTelemetry,
           aBuilder.m_bPerAssertionResultTelemetry);
    m_sPhase = aBuilder.m_sPhase;
    m_aErrorHandler = aBuilder.m_aErrorHandler;
    m_aXsltProcessor = aBuilder.m_aXsltProcessor != null ? aBuilder.m_aXsltProcessor
                                                         : SchematronXsltProcessorRegistry.getDefaultProcessor ();
    m_aURIResolver = aBuilder.m_aURIResolver;
    m_aEffectiveURIResolver = m_aURIResolver != null ? m_aURIResolver
                                                     : new DefaultTransformURIResolver ().setDefaultBase (SchematronXSLTBaseURL.findBaseURL (aBuilder.m_aResource));
    m_aErrorListener = aBuilder.m_aErrorListener;
    m_eXsltVersion = aBuilder.m_eXsltVersion;
    m_bForceCacheResult = aBuilder.m_bForceCacheResult;
    m_aClock = aBuilder.m_aClock;
  }

  /**
   * @return The phase to be used. May be <code>null</code>.
   */
  @Nullable
  public final String getPhase ()
  {
    return m_sPhase;
  }

  /**
   * @return The error handler used during reading. Never <code>null</code>.
   */
  @NonNull
  public final IPSErrorHandler getErrorHandler ()
  {
    return m_aErrorHandler;
  }

  /**
   * Lazily read the Schematron source into a {@link PSSchema}.
   *
   * @return The parsed schema. Never <code>null</code>.
   * @throws SchematronReadException
   *         if the source cannot be read.
   */
  @NonNull
  public final PSSchema getOrReadSchema () throws SchematronReadException
  {
    if (m_aSchema == null)
    {
      final PSReader aReader = new PSReader (getResource (), m_aErrorHandler, getEntityResolver ());
      // The XSLT based engine understands XSLT sequence constructors in <sch:let> bodies
      aReader.setPreserveLetBodyElements (true);
      m_aSchema = aReader.readSchema ();
      if (m_aSchema == null)
        throw new SchematronReadException (getResource (), "Failed to read Schematron from " + getResource ());
    }
    return m_aSchema;
  }

  /**
   * @return The XSLT processor that compiles and runs the generated XSLT. Never <code>null</code>.
   * @since 11.1.0
   */
  @NonNull
  public final ISchematronXsltProcessor getXsltProcessor ()
  {
    return m_aXsltProcessor;
  }

  /**
   * @return The custom {@link URIResolver} used for {@code xsl:include} / {@code xsl:import}
   *         resolution at compile time and {@code document()} / {@code doc()} resolution at run
   *         time. May be <code>null</code>, in which case URIs are resolved relative to the
   *         Schematron, as by the other XSLT based engines.
   */
  @Nullable
  public final URIResolver getURIResolver ()
  {
    return m_aURIResolver;
  }

  /**
   * @return The JAXP {@link ErrorListener} used during stylesheet compilation and transformation.
   *         May be <code>null</code>, in which case the errors are logged.
   */
  @Nullable
  public final ErrorListener getErrorListener ()
  {
    return m_aErrorListener;
  }

  /**
   * @return The XSLT language version written to the generated stylesheet's {@code version}
   *         attribute. Never <code>null</code>; defaults to {@link EXsltVersion#DEFAULT}.
   * @since 11.2.0
   */
  @NonNull
  @ChangeNextMajorRelease ("Remove - getXsltVersion returns EXsltVersion")
  public final EXsltVersion getGeneralXsltVersion ()
  {
    return m_eXsltVersion;
  }

  /**
   * @return The XSLT language version written to the generated stylesheet's {@code version}
   *         attribute. Never <code>null</code>.
   * @deprecated since 11.2.0 - use {@link #getGeneralXsltVersion()} instead.
   */
  @NonNull
  @Deprecated (forRemoval = true, since = "11.2.0")
  @ChangeNextMajorRelease ("Return EXsltVersion")
  @SuppressWarnings ("removal")
  public final EPureXsltVersion getXsltVersion ()
  {
    return EPureXsltVersion.getFromXsltVersion (m_eXsltVersion);
  }

  /**
   * @return <code>true</code> if {@link SchematronPureXsltCache} is consulted even when a custom
   *         {@link URIResolver} or {@link ErrorListener} is installed. Default is
   *         {@link #DEFAULT_FORCE_CACHE_RESULT}.
   */
  public final boolean isForceCacheResult ()
  {
    return m_bForceCacheResult;
  }

  /**
   * @return The clock that gives the value of <code>fn:current-dateTime()</code> (and so of
   *         <code>fn:current-date()</code> and <code>fn:current-time()</code>) for each validation,
   *         or <code>null</code> if the XSLT processor uses the system clock and the default time
   *         zone. The clock is read once per validation, and the offset of its time zone at that
   *         instant is the implicit time zone of the transformation.
   * @since 11.1.0
   */
  @Nullable
  public final Clock getClock ()
  {
    return m_aClock;
  }

  /**
   * {@inheritDoc}
   * <p>
   * Like the other engines, the Schematron is valid if the XSLT created from it compiles. The
   * compiled XSLT is taken from the {@link SchematronPureXsltCache} if possible, and kept for the
   * validations of this resource.
   * </p>
   */
  @Override
  public boolean isValidSchematron ()
  {
    try
    {
      return getOrCompileXSLTProvider () != null;
    }
    catch (final Exception ex)
    {
      LOGGER.error ("Schematron could not be compiled: " + ex.getMessage ());
      return false;
    }
  }

  /**
   * @return A {@link SchematronPureXsltConfig} snapshot of this resource's compile-time state.
   *         Runtime-only fields (telemetry toggles) are intentionally not propagated.
   */
  @NonNull
  public final SchematronPureXsltConfig toConfig ()
  {
    return SchematronPureXsltConfig.builder (getResource ())
                                   .phase (m_sPhase)
                                   .xsltVersion (m_eXsltVersion)
                                   .xsltProcessor (m_aXsltProcessor)
                                   .errorHandler (m_aErrorHandler != null ? m_aErrorHandler
                                                                          : new LoggingPSErrorHandler ())
                                   .entityResolver (getEntityResolver ())
                                   .uriResolver (m_aURIResolver)
                                   .errorListener (m_aErrorListener)
                                   .forceCacheResult (m_bForceCacheResult)
                                   .build ();
  }

  /**
   * Run {@code aBody} optionally wrapped in a telemetry span. When {@link #isTelemetry()} is off
   * the body runs directly with no span overhead.
   */
  @Nullable
  private <T> T _phase (@NonNull final String sSpanName,
                        @NonNull final IThrowingSupplier <T, Exception> aBody) throws Exception
  {
    if (!isTelemetry ())
      return aBody.get ();

    try (final ITelemetrySpan aSpan = Telemetry.startSpan (sSpanName, ETelemetrySpanKind.INTERNAL))
    {
      try
      {
        final T r = aBody.get ();
        aSpan.setStatusOk ();
        return r;
      }
      catch (final Exception ex)
      {
        aSpan.recordException (ex).setStatusError (ex.getMessage ());
        throw ex;
      }
    }
  }

  @NonNull
  private ITelemetrySpan _maybeStartSpan (@NonNull final String sSpanName)
  {
    return isTelemetry () ? Telemetry.startSpan (sSpanName, ETelemetrySpanKind.INTERNAL)
                          : Telemetry.NoOpTelemetrySpan.INSTANCE;
  }

  /**
   * Lazily generate the XSLT stylesheet from the parsed schema and compile it with the XSLT
   * processor. Public since 11.2.2, so that tools can access the generated XSLT document
   * ({@link ISchematronXSLTBasedProvider#getXSLTDocument()}) and create transformers of it, as
   * with the other XSLT based engines.
   *
   * @return The XSLT provider with the compiled XSLT. Never <code>null</code>.
   * @throws Exception
   *         on read or compile failure.
   * @since 11.1.0
   */
  @NonNull
  public final ISchematronXSLTBasedProvider getOrCompileXSLTProvider () throws Exception
  {
    if (m_aXSLTProvider != null)
      return m_aXSLTProvider;

    // Cache participation:
    // isUseCache() (inherited) controls the shared module-level cache as a whole;
    // m_bForceCacheResult overrides the safety bypass when custom hooks are installed.
    // Custom URI/Error hooks bypass the cache unless setForceCacheResult(true) was called, because
    // the cache key does not contain them and they can change what is compiled.
    final boolean bHaveCustomHooks = m_aURIResolver != null || m_aErrorListener != null;
    final boolean bCacheable = isUseCache () && (!bHaveCustomHooks || m_bForceCacheResult);

    final SchematronPureXsltConfig aConfig = SchematronPureXsltConfig.builder (getResource ())
                                                                     .phase (m_sPhase)
                                                                     .xsltVersion (m_eXsltVersion)
                                                                     .xsltProcessor (m_aXsltProcessor)
                                                                     .errorHandler (m_aErrorHandler != null ? m_aErrorHandler
                                                                                                            : new LoggingPSErrorHandler ())
                                                                     .entityResolver (getEntityResolver ())
                                                                     .uriResolver (m_aURIResolver)
                                                                     .errorListener (m_aErrorListener)
                                                                     .forceCacheResult (true)
                                                                     .build ();
    if (bCacheable)
    {
      // One-shot compile through the cache. Phase spans (parse / preprocess / generate / compile)
      // intentionally do not fire here: on a cache hit no work happens; on a cache miss the spans
      // would only paint a misleading picture compared to the cached fast path. The
      // schematron.validate.duration histogram still reflects the wall-clock cost.
      m_aXSLTProvider = SchematronPureXsltCache.shared ().getOrCompile (aConfig);
      if (m_aXSLTProvider == null)
        throw new SchematronException ("Failed to compile pure-XSLT for " + getResource ());
      return m_aXSLTProvider;
    }

    // Inline path - bypasses the cache, exposes each pipeline phase to telemetry.
    aConfig.checkXsltVersionSupported ();
    final PSSchema aRaw = _phase (CSchematronTelemetry.SPAN_PARSE, this::getOrReadSchema);

    final PSPreprocessor aPreprocessor = PSPreprocessor.createPreprocessorWithoutInformationLoss (PureXsltQueryBindingTransform.getInstance ());
    final PSSchema aSchema = _phase (CSchematronTelemetry.SPAN_PREPROCESS,
                                     () -> aPreprocessor.getAsPreprocessedSchema (aRaw));

    final Document aXsltDoc;
    try (final ITelemetrySpan aSpan = _maybeStartSpan (CSchematronTelemetry.SPAN_GENERATE))
    {
      // With the linear location functions if the processor has them
      aXsltDoc = PureXsltStylesheetGenerator.generate (aSchema,
                                                       m_sPhase,
                                                       m_eXsltVersion,
                                                       m_aXsltProcessor.isAllLocationFunctionsAvailable ());
    }

    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("Generated XSLT for pure XSLT validation:\n" +
                    XMLWriter.getNodeAsString (aXsltDoc,
                                               new XMLWriterSettings ().setUseExistingNamespaceDeclarations (true)));

    try (final ITelemetrySpan aSpan = _maybeStartSpan (CSchematronTelemetry.SPAN_COMPILE))
    {
      m_aXSLTProvider = new SchematronProviderXSLTFromPureXslt (m_aXsltProcessor,
                                                                aXsltDoc,
                                                                aConfig.compileXslt (aXsltDoc));
    }
    return m_aXSLTProvider;
  }

  /**
   * Create the source to validate. A DOM document is converted into the tree model of the XSLT
   * processor once per validation, so the XSLT does not navigate the DOM.
   */
  @NonNull
  private Source _createSource (@NonNull final Node aXMLNode, @Nullable final String sBaseURI) throws Exception
  {
    return SchematronXSLTValidator.createSourceForNode (getOrCompileXSLTProvider (), aXMLNode, sBaseURI);
  }

  @NonNull
  private SchematronOutputType _doValidate (@NonNull final Node aXMLNode,
                                            @Nullable final String sBaseURI) throws Exception
  {
    final ISchematronXSLTBasedProvider aProvider = getOrCompileXSLTProvider ();

    // Feed the SVRL output directly into JAXB, without building an intermediate DOM
    final SchematronOutputType aSVRL;
    try (final ITelemetrySpan aSpan = _maybeStartSpan (CSchematronTelemetry.SPAN_EXECUTE))
    {
      aSVRL = SchematronXSLTValidator.applyToSVRL (aProvider,
                                                   _createSource (aXMLNode, sBaseURI),
                                                   m_aErrorListener,
                                                   m_aEffectiveURIResolver,
                                                   null,
                                                   false,
                                                   null,
                                                   m_aClock);
    }
    if (aSVRL == null)
    {
      // Error case only: run again into a DOM, to show what was created
      final Document aResultDoc = SchematronXSLTValidator.applyValidation (aProvider,
                                                                           _createSource (aXMLNode, sBaseURI),
                                                                           m_aErrorListener,
                                                                           m_aEffectiveURIResolver,
                                                                           null,
                                                                           null,
                                                                           m_aClock);
      throw new IllegalStateException ("The XSLT transformation did not produce a parseable SVRL document:\n" +
                                       (aResultDoc == null ? "null"
                                                           : XMLWriter.getNodeAsString (aResultDoc,
                                                                                        new XMLWriterSettings ().setIndent (EXMLSerializeIndent.INDENT_AND_ALIGN))));
    }
    return aSVRL;
  }

  @Override
  @NonNull
  public EValidity getSchematronValidity (@NonNull final Node aXMLNode,
                                          @Nullable final String sBaseURI) throws Exception
  {
    if (!isTelemetry ())
    {
      // Only look for a failed assert while the SVRL output is created, without building the SVRL
      // object. With telemetry, the complete SVRL is needed to emit the metrics.
      final ISchematronXSLTBasedProvider aProvider = getOrCompileXSLTProvider ();
      final Transformer aTransformer = aProvider.getXSLTTransformer ();
      aTransformer.setErrorListener (m_aErrorListener != null ? m_aErrorListener
                                                              : new LoggingTransformErrorListener (Locale.US));
      aTransformer.setURIResolver (m_aEffectiveURIResolver);
      final Source aSource = aProvider.getXsltProcessor ()
                                      .getEffectiveSource (_createSource (aXMLNode, sBaseURI), aTransformer);
      final FailedAssertDetector aDetector = new FailedAssertDetector ();
      aTransformer.transform (aSource, new SAXResult (aDetector));
      return EValidity.valueOf (!aDetector.m_bFailedAssert);
    }

    final SchematronOutputType aSVRL = applySchematronValidationToSVRL (aXMLNode, sBaseURI);
    if (aSVRL == null)
      return EValidity.INVALID;

    for (final Object aObj : aSVRL.getActivePatternOrActiveGroupAndFiredRule ())
      if (aObj instanceof FailedAssert)
        return EValidity.INVALID;

    return EValidity.VALID;
  }

  @Override
  @Nullable
  public Document applySchematronValidation (@NonNull final Node aXMLNode,
                                             @Nullable final String sBaseURI) throws Exception
  {
    final SchematronOutputType aSVRL = applySchematronValidationToSVRL (aXMLNode, sBaseURI);
    if (aSVRL == null)
      return null;
    return new SVRLMarshaller ().getAsDocument (aSVRL);
  }

  @Override
  @NonNull
  public SchematronOutputType applySchematronValidationToSVRL (@NonNull final Node aXMLNode,
                                                               @Nullable final String sBaseURI) throws Exception
  {
    if (!isTelemetry ())
      return _doValidate (aXMLNode, sBaseURI);

    final StopWatch aSW = StopWatch.createdStarted ();
    try (final ITelemetrySpan aRootSpan = Telemetry.startSpan (CSchematronTelemetry.SPAN_VALIDATE,
                                                               ETelemetrySpanKind.INTERNAL))
    {
      aRootSpan.setAttribute (CSchematronTelemetry.ATTR_ENGINE, PureXsltTelemetry.ENGINE_VALUE);
      if (m_sPhase != null)
        aRootSpan.setAttribute (CSchematronTelemetry.ATTR_PHASE, m_sPhase);
      try
      {
        final SchematronOutputType aSVRL = _doValidate (aXMLNode, sBaseURI);

        aSW.stop ();
        final double dDurationMs = aSW.getNanos () / (double) CGlobal.NANOSECONDS_PER_MILLISECOND;
        SvrlTelemetryEmitter.emitPostHoc (aSVRL,
                                          PureXsltTelemetry.ENGINE_VALUE,
                                          isPerAssertionResultTelemetry (),
                                          dDurationMs);
        aRootSpan.setStatusOk ();
        return aSVRL;
      }
      catch (final Exception ex)
      {
        aRootSpan.recordException (ex).setStatusError (ex.getMessage ());
        throw ex;
      }
    }
  }

  // --- Builder factories ---

  /**
   * @param aResource
   *        The Schematron resource. May not be <code>null</code>.
   * @return A new {@link Builder} that produces a configured {@link SchematronResourcePureXslt}.
   *         Never <code>null</code>.
   */
  @NonNull
  public static Builder builder (@NonNull final IReadableResource aResource)
  {
    return new Builder (aResource);
  }

  /**
   * @param sSCHPath
   *        The classpath relative path to the Schematron file. May neither be <code>null</code> nor
   *        empty.
   * @return A new {@link Builder} reading the Schematron from the default classloader. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromClassPath (@NonNull @Nonempty final String sSCHPath)
  {
    return new Builder (new ClassPathResource (sSCHPath));
  }

  /**
   * @param sSCHPath
   *        The classpath relative path to the Schematron file. May neither be <code>null</code> nor
   *        empty.
   * @param aClassLoader
   *        The class loader to be used. May be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the given classloader. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromClassPath (@NonNull @Nonempty final String sSCHPath,
                                              @Nullable final ClassLoader aClassLoader)
  {
    return new Builder (new ClassPathResource (sSCHPath, aClassLoader));
  }

  /**
   * @param sSCHPath
   *        The file system path to the Schematron file. May neither be <code>null</code> nor empty.
   * @return A new {@link Builder} reading the Schematron from the file system. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromFile (@NonNull @Nonempty final String sSCHPath)
  {
    return new Builder (new FileSystemResource (sSCHPath));
  }

  /**
   * @param aSCHFile
   *        The Schematron file. May not be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the given file. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromFile (@NonNull final File aSCHFile)
  {
    return new Builder (new FileSystemResource (aSCHFile));
  }

  /**
   * @param sSCHURL
   *        The URL to the Schematron rules. May neither be <code>null</code> nor empty.
   * @return A new {@link Builder} reading the Schematron from the given URL. Never
   *         <code>null</code>.
   * @throws MalformedURLException
   *         In case an invalid URL is provided
   */
  @NonNull
  public static Builder builderFromURL (@NonNull @Nonempty final String sSCHURL) throws MalformedURLException
  {
    return new Builder (new URLResource (sSCHURL));
  }

  /**
   * @param aSCHURL
   *        The URL to the Schematron rules. May not be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the given URL. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromURL (@NonNull final URL aSCHURL)
  {
    return new Builder (new URLResource (aSCHURL));
  }

  /**
   * @param sResourceID
   *        Resource ID to be used as the cache key. Should neither be <code>null</code> nor empty.
   * @param aSchematronIS
   *        The {@link InputStream} to read the Schematron rules from. May not be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the given input stream. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromInputStream (@NonNull @Nonempty final String sResourceID,
                                                @NonNull final InputStream aSchematronIS)
  {
    return new Builder (new ReadableResourceInputStream (sResourceID, aSchematronIS));
  }

  /**
   * @param aSchematron
   *        The byte array representing the Schematron. May not be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the given byte array. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromByteArray (@NonNull final byte [] aSchematron)
  {
    return new Builder (new ReadableResourceByteArray (aSchematron));
  }

  /**
   * @param sSchematron
   *        The String representing the Schematron. May not be <code>null</code>.
   * @param aCharset
   *        The charset used to encode the string to bytes. May not be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the encoded string bytes. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromString (@NonNull final String sSchematron, @NonNull final Charset aCharset)
  {
    return builderFromByteArray (sSchematron.getBytes (aCharset));
  }

  /**
   * @param sSchematron
   *        The String representing the Schematron. May not be <code>null</code>.
   * @return A new {@link Builder} reading the Schematron from the encoded string bytes. Never
   *         <code>null</code>.
   */
  @NonNull
  public static Builder builderFromString (@NonNull final String sSchematron)
  {
    return builderFromString (sSchematron, StandardCharsets.UTF_8);
  }

  // === Eager-compile shortcuts ===

  /**
   * Convenience: equivalent to {@code builder(aResource).buildCached()}.
   *
   * @param aResource
   *        The Schematron resource. May not be <code>null</code>.
   * @return The fully compiled resource. Never <code>null</code>.
   * @throws SchematronException
   *         on compilation error.
   */
  @NonNull
  public static SchematronResourcePureXslt compileCached (@NonNull final IReadableResource aResource) throws SchematronException
  {
    return builder (aResource).buildCached ();
  }

  /**
   * Convenience: equivalent to {@code builder(aResource).buildCached(aCache)}.
   *
   * @param aResource
   *        The Schematron resource. May not be <code>null</code>.
   * @param aCache
   *        The cache instance to use. May not be <code>null</code>.
   * @return The fully compiled resource. Never <code>null</code>.
   * @throws SchematronException
   *         on compilation error.
   */
  @NonNull
  public static SchematronResourcePureXslt compileCached (@NonNull final IReadableResource aResource,
                                                          @NonNull final SchematronPureXsltCache aCache) throws SchematronException
  {
    return builder (aResource).buildCached (aCache);
  }

  /**
   * Convenience: equivalent to {@code builder(aResource).buildUncached()}.
   *
   * @param aResource
   *        The Schematron resource. May not be <code>null</code>.
   * @return The configured resource. Never <code>null</code>.
   * @throws SchematronException
   *         on compilation error.
   */
  @NonNull
  public static SchematronResourcePureXslt compileUncached (@NonNull final IReadableResource aResource) throws SchematronException
  {
    return builder (aResource).buildUncached ();
  }

  // === Builder ===

  /**
   * Fluent builder for {@link SchematronResourcePureXslt}. Not thread-safe.
   */
  @NotThreadSafe
  public static final class Builder implements IBuilder <SchematronResourcePureXslt>
  {
    private final IReadableResource m_aResource;
    private boolean m_bUseCache = AbstractSchematronResource.DEFAULT_USE_CACHE;
    private boolean m_bLenient = com.helger.schematron.CSchematron.DEFAULT_ALLOW_DEPRECATED_NAMESPACES;
    private EntityResolver m_aEntityResolver;
    private boolean m_bEntityResolverSet;
    private String m_sPhase;
    private IPSErrorHandler m_aErrorHandler = new LoggingPSErrorHandler ();
    private ISchematronXsltProcessor m_aXsltProcessor;
    private URIResolver m_aURIResolver;
    private ErrorListener m_aErrorListener;
    private EXsltVersion m_eXsltVersion = EXsltVersion.DEFAULT;
    private boolean m_bUseTelemetry;
    private boolean m_bPerAssertionResultTelemetry;
    private boolean m_bForceCacheResult = DEFAULT_FORCE_CACHE_RESULT;
    private Clock m_aClock;

    Builder (@NonNull final IReadableResource aResource)
    {
      ValueEnforcer.notNull (aResource, "Resource");
      m_aResource = aResource;
    }

    /**
     * @param b
     *        <code>true</code> to participate in the compilation cache, <code>false</code> to
     *        bypass it. Default is {@link AbstractSchematronResource#DEFAULT_USE_CACHE}.
     * @return this for chaining
     */
    @NonNull
    public Builder useCache (final boolean b)
    {
      m_bUseCache = b;
      return this;
    }

    /**
     * @param b
     *        <code>true</code> to allow deprecated Schematron namespaces, <code>false</code> for
     *        strict mode.
     * @return this for chaining
     */
    @NonNull
    public Builder lenient (final boolean b)
    {
      m_bLenient = b;
      return this;
    }

    /**
     * @param a
     *        The XML entity resolver, or <code>null</code> to disable entity resolution. Replaces
     *        the resource-derived default.
     * @return this for chaining
     */
    @NonNull
    public Builder entityResolver (@Nullable final EntityResolver a)
    {
      m_aEntityResolver = a;
      m_bEntityResolverSet = true;
      return this;
    }

    /**
     * @param s
     *        The Schematron phase to use, or <code>null</code> for the default phase.
     * @return this for chaining
     */
    @NonNull
    public Builder phase (@Nullable final String s)
    {
      m_sPhase = s;
      return this;
    }

    /**
     * @param a
     *        The Schematron error handler. May not be <code>null</code>.
     * @return this for chaining
     */
    @NonNull
    public Builder errorHandler (@NonNull final IPSErrorHandler a)
    {
      ValueEnforcer.notNull (a, "ErrorHandler");
      m_aErrorHandler = a;
      return this;
    }

    /**
     * @param a
     *        The XSLT processor that compiles and runs the generated XSLT, or <code>null</code> for
     *        the only one on the class path (see
     *        {@link SchematronXsltProcessorRegistry#getDefaultProcessor()}).
     * @return this for chaining
     * @since 11.1.0
     */
    @NonNull
    public Builder xsltProcessor (@Nullable final ISchematronXsltProcessor a)
    {
      m_aXsltProcessor = a;
      return this;
    }

    /**
     * @param a
     *        The URI resolver, or <code>null</code> for the engine default.
     * @return this for chaining
     */
    @NonNull
    public Builder uriResolver (@Nullable final URIResolver a)
    {
      m_aURIResolver = a;
      return this;
    }

    /**
     * @param a
     *        The JAXP error listener, or <code>null</code> for the engine default.
     * @return this for chaining
     */
    @NonNull
    public Builder errorListener (@Nullable final ErrorListener a)
    {
      m_aErrorListener = a;
      return this;
    }

    /**
     * @param e
     *        The XSLT version for the generated stylesheet. May not be <code>null</code>.
     * @return this for chaining
     * @since 11.2.0
     */
    @NonNull
    public Builder xsltVersion (@NonNull final EXsltVersion e)
    {
      ValueEnforcer.notNull (e, "XsltVersion");
      m_eXsltVersion = e;
      return this;
    }

    /**
     * @param e
     *        The XSLT version for the generated stylesheet. May not be <code>null</code>.
     * @return this for chaining
     * @deprecated since 11.2.0 - use {@link #xsltVersion(EXsltVersion)} instead.
     */
    @NonNull
    @Deprecated (forRemoval = true, since = "11.2.0")
    @SuppressWarnings ("removal")
    public Builder xsltVersion (@NonNull final EPureXsltVersion e)
    {
      ValueEnforcer.notNull (e, "XsltVersion");
      return xsltVersion (e.getXsltVersion ());
    }

    /**
     * @param b
     *        <code>true</code> to enable aggregate-level telemetry.
     * @return this for chaining
     */
    @NonNull
    public Builder telemetry (final boolean b)
    {
      m_bUseTelemetry = b;
      return this;
    }

    /**
     * @param b
     *        <code>true</code> to enable per-assertion telemetry spans (only meaningful when
     *        {@link #telemetry(boolean)} is also <code>true</code>).
     * @return this for chaining
     */
    @NonNull
    public Builder perAssertionResultTelemetry (final boolean b)
    {
      m_bPerAssertionResultTelemetry = b;
      return this;
    }

    /**
     * @param b
     *        <code>true</code> to force cache use even when custom URI/Error hooks are set. Default
     *        is {@link #DEFAULT_FORCE_CACHE_RESULT}.
     * @return this for chaining
     */
    @NonNull
    public Builder forceCacheResult (final boolean b)
    {
      m_bForceCacheResult = b;
      return this;
    }

    /**
     * Set the clock that gives the value of <code>fn:current-dateTime()</code> (and so of
     * <code>fn:current-date()</code> and <code>fn:current-time()</code>) for each validation. The
     * clock is read once per validation, and the offset of its time zone at that instant is the
     * implicit time zone of the transformation, which applies to all date and time values without a
     * time zone. Use e.g. <code>Clock.system (ZoneId.of ("Asia/Riyadh"))</code> for the time zone
     * of the rules, or <code>Clock.fixed (...)</code> for a fixed point in time. It is a setting of
     * the execution, so it does not affect the compilation or the cache.
     *
     * @param a
     *        The clock to use, or <code>null</code> for the default of the XSLT processor (the
     *        system clock and the default time zone). Default is <code>null</code>.
     * @return this for chaining
     * @since 11.1.0
     */
    @NonNull
    public Builder clock (@Nullable final Clock a)
    {
      m_aClock = a;
      return this;
    }

    /**
     * @return A new {@link SchematronResourcePureXslt} configured with the values of this builder.
     *         Never <code>null</code>.
     */
    @NonNull
    public SchematronResourcePureXslt build ()
    {
      return new SchematronResourcePureXslt (this);
    }

    /**
     * Build the resource and eagerly compile via the {@link SchematronPureXsltCache#shared() shared
     * cache}. Pre-warms the cache for any subsequent caller with the same config and surfaces
     * compilation failures as {@link SchematronException} rather than letting them appear lazily on
     * first validation.
     *
     * @return The fully compiled resource. Never <code>null</code>.
     * @throws SchematronException
     *         on compilation error.
     */
    @NonNull
    public SchematronResourcePureXslt buildCached () throws SchematronException
    {
      useCache (true);
      final SchematronResourcePureXslt ret = build ();
      SchematronPureXsltCache.shared ().getOrCompile (ret.toConfig ());
      return ret;
    }

    /**
     * Build the resource and eagerly compile via the supplied cache.
     *
     * @param aCache
     *        The cache instance to use. May not be <code>null</code>.
     * @return The fully compiled resource. Never <code>null</code>.
     * @throws SchematronException
     *         on compilation error.
     */
    @NonNull
    public SchematronResourcePureXslt buildCached (@NonNull final SchematronPureXsltCache aCache) throws SchematronException
    {
      ValueEnforcer.notNull (aCache, "Cache");
      useCache (true);
      final SchematronResourcePureXslt ret = build ();
      aCache.getOrCompile (ret.toConfig ());
      return ret;
    }

    /**
     * Build the resource and eagerly compile without using any cache. The compiled XSLT is kept in
     * the resource, so subsequent validation calls do not compile again. Useful as a fail-fast
     * verification at construction time.
     *
     * @return The configured resource. Never <code>null</code>.
     * @throws SchematronException
     *         on compilation error.
     */
    @NonNull
    public SchematronResourcePureXslt buildUncached () throws SchematronException
    {
      useCache (false);
      final SchematronResourcePureXslt ret = build ();
      // Keep the result so that the first validation does not compile again
      ret.m_aXSLTProvider = ret.toConfig ().compile ();
      return ret;
    }
  }
}
