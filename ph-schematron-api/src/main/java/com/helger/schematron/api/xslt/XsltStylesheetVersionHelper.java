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
package com.helger.schematron.api.xslt;

import java.io.IOException;
import java.io.InputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.ErrorListener;
import javax.xml.transform.TransformerException;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.helger.annotation.concurrent.Immutable;
import com.helger.base.string.StringHelper;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.CSchematron;
import com.helger.schematron.EXsltVersion;
import com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor;

/**
 * Helper to determine the XSLT version that a stylesheet declares. Only the root element is read.
 *
 * @author Philip Helger
 * @since 11.2.0
 */
@Immutable
public final class XsltStylesheetVersionHelper
{
  private static final Logger LOGGER = LoggerFactory.getLogger (XsltStylesheetVersionHelper.class);

  /**
   * The declared version of a stylesheet together with the information whether its root element is
   * an <code>xsl:package</code>.
   *
   * @param version
   *        The declared version. May be <code>null</code>.
   * @param isPackage
   *        <code>true</code> if the root element is an <code>xsl:package</code>.
   */
  private record DeclaredVersion (@Nullable String version, boolean isPackage)
  {}

  private XsltStylesheetVersionHelper ()
  {}

  @NonNull
  private static XMLInputFactory _createXMLInputFactory ()
  {
    final XMLInputFactory aFactory = XMLInputFactory.newFactory ();
    // Only the root element is needed - never resolve anything
    aFactory.setProperty (XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
    aFactory.setProperty (XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
    aFactory.setProperty (XMLInputFactory.IS_NAMESPACE_AWARE, Boolean.TRUE);
    return aFactory;
  }

  private static boolean _isXsltRootElement (@Nullable final String sNamespaceURI, @Nullable final String sLocalName)
  {
    return CSchematron.NAMESPACE_URI_XSL.equals (sNamespaceURI) &&
           ("stylesheet".equals (sLocalName) || "transform".equals (sLocalName) || "package".equals (sLocalName));
  }

  private static boolean _isXsltPackage (@Nullable final String sNamespaceURI, @Nullable final String sLocalName)
  {
    return CSchematron.NAMESPACE_URI_XSL.equals (sNamespaceURI) && "package".equals (sLocalName);
  }

  /**
   * Get the XSLT version a processor needs to run a stylesheet. This is the declared version, except
   * for an <code>xsl:package</code>: it was introduced in XSLT 3.0, so it requires XSLT 3.0 even if
   * it declares a lower version (which only enables the backwards compatible behaviour of its
   * content).
   *
   * @param eDeclared
   *        The declared version. May not be <code>null</code>.
   * @param bIsPackage
   *        <code>true</code> if the root element is an <code>xsl:package</code>.
   * @return The required version. Never <code>null</code>.
   */
  @NonNull
  private static EXsltVersion _getRequiredVersion (@NonNull final EXsltVersion eDeclared, final boolean bIsPackage)
  {
    return bIsPackage && eDeclared.isLT (EXsltVersion.XSLT_3_0) ? EXsltVersion.XSLT_3_0 : eDeclared;
  }

  /**
   * Read the declared version from the root element.
   *
   * @param aXSLTResource
   *        The stylesheet to read. May not be <code>null</code>.
   * @return The declared version (<code>null</code> if the root element declares none) and whether
   *         the root element is an <code>xsl:package</code>. Never <code>null</code>.
   * @throws IOException
   *         If the resource cannot be read
   * @throws XMLStreamException
   *         If the resource is no XML
   */
  @NonNull
  private static DeclaredVersion _readDeclaredVersion (@NonNull final IReadableResource aXSLTResource) throws IOException,
                                                                                                          XMLStreamException
  {
    try (final InputStream aIS = aXSLTResource.getInputStream ())
    {
      if (aIS == null)
        throw new IOException ("The resource cannot be opened");

      final XMLStreamReader aReader = _createXMLInputFactory ().createXMLStreamReader (aIS);
      try
      {
        while (aReader.hasNext ())
          if (aReader.next () == XMLStreamConstants.START_ELEMENT)
          {
            final String sVersion;
            if (_isXsltRootElement (aReader.getNamespaceURI (), aReader.getLocalName ()))
              sVersion = aReader.getAttributeValue (null, "version");
            else
            {
              // A simplified stylesheet has the version in the XSLT namespace
              sVersion = aReader.getAttributeValue (CSchematron.NAMESPACE_URI_XSL, "version");
            }
            return new DeclaredVersion (StringHelper.trim (sVersion),
                                        _isXsltPackage (aReader.getNamespaceURI (), aReader.getLocalName ()));
          }
      }
      finally
      {
        aReader.close ();
      }
    }
    throw new XMLStreamException ("The resource contains no element");
  }

  /**
   * Get the XSLT version that the provided stylesheet declares: the <code>version</code> attribute
   * of an <code>xsl:stylesheet</code>, <code>xsl:transform</code> or <code>xsl:package</code> root
   * element, or the <code>xsl:version</code> attribute of the root element of a simplified
   * stylesheet.
   *
   * @param aXSLTResource
   *        The stylesheet to read. May not be <code>null</code>.
   * @return The declared version as provided in the stylesheet, or <code>null</code> if the resource
   *         cannot be read, is no XML or declares no version.
   */
  @Nullable
  public static String getDeclaredVersion (@NonNull final IReadableResource aXSLTResource)
  {
    try
    {
      return _readDeclaredVersion (aXSLTResource).version ();
    }
    catch (final IOException | XMLStreamException ex)
    {
      LOGGER.warn ("Failed to read the XSLT version of " + aXSLTResource + ": " + ex.getMessage ());
      return null;
    }
  }

  /**
   * Get the XSLT version that the provided stylesheet document declares. See
   * {@link #getDeclaredVersion(IReadableResource)} for the rules.
   *
   * @param aXsltDoc
   *        The stylesheet document. May not be <code>null</code>.
   * @return The declared version as provided in the stylesheet, or <code>null</code> if the
   *         document has no root element or declares no version.
   */
  @Nullable
  public static String getDeclaredVersion (@NonNull final Document aXsltDoc)
  {
    final Element eRoot = aXsltDoc.getDocumentElement ();
    if (eRoot == null)
      return null;

    final String sVersion;
    if (_isXsltRootElement (eRoot.getNamespaceURI (), eRoot.getLocalName ()))
      sVersion = eRoot.getAttribute ("version");
    else
    {
      // A simplified stylesheet has the version in the XSLT namespace
      sVersion = eRoot.getAttributeNS (CSchematron.NAMESPACE_URI_XSL, "version");
    }
    return StringHelper.isEmpty (sVersion) ? null : sVersion.trim ();
  }

  /**
   * Report an error of an XSLT version check: it is logged and passed to the error listener as a
   * fatal error.
   *
   * @param aErrorListener
   *        The error listener to notify. May be <code>null</code>.
   * @param sErrorMsg
   *        The error message. May not be <code>null</code>.
   */
  public static void reportError (@Nullable final ErrorListener aErrorListener, @NonNull final String sErrorMsg)
  {
    LOGGER.error (sErrorMsg);
    if (aErrorListener != null)
      try
      {
        aErrorListener.fatalError (new TransformerException (sErrorMsg));
      }
      catch (final TransformerException ex)
      {
        // The error listener may rethrow - the error is already logged
      }
  }

  /**
   * Check if the XSLT processor supports the XSLT version that a created stylesheet declares (e.g.
   * the stylesheet that an engine created from a Schematron). A stylesheet that declares no version
   * or an unknown one is left to the XSLT processor. An <code>xsl:package</code> requires at least
   * XSLT 3.0, because it was introduced in XSLT 3.0.
   *
   * @param aXsltDoc
   *        The created stylesheet. May not be <code>null</code>.
   * @param sXsltDisplayName
   *        The name of the stylesheet for the error message, e.g. the ID of the Schematron
   *        resource. May not be <code>null</code>.
   * @param aXsltProcessor
   *        The XSLT processor that is to compile the stylesheet. May not be <code>null</code>.
   * @param aErrorListener
   *        The error listener that receives the error. May be <code>null</code>.
   * @return <code>true</code> if the stylesheet can be compiled, <code>false</code> if the XSLT
   *         processor does not support its version. In this case the error was reported via
   *         {@link #reportError(ErrorListener, String)}.
   */
  public static boolean checkXsltProcessorSupport (@NonNull final Document aXsltDoc,
                                                   @NonNull final String sXsltDisplayName,
                                                   @NonNull final ISchematronXsltProcessor aXsltProcessor,
                                                   @Nullable final ErrorListener aErrorListener)
  {
    final EXsltVersion eDeclared = EXsltVersion.getFromDeclaredVersionOrNull (getDeclaredVersion (aXsltDoc));
    if (eDeclared == null)
      return true;

    final Element eRoot = aXsltDoc.getDocumentElement ();
    final boolean bIsPackage = _isXsltPackage (eRoot.getNamespaceURI (), eRoot.getLocalName ());
    final EXsltVersion eRequired = _getRequiredVersion (eDeclared, bIsPackage);
    if (aXsltProcessor.isXsltVersionSupported (eRequired))
      return true;

    reportError (aErrorListener,
                 "The XSLT processor '" +
                                 aXsltProcessor.getID () +
                                 "' supports at most XSLT " +
                                 aXsltProcessor.getMaxSupportedXsltVersion ().getID () +
                                 ", but the XSLT created from '" +
                                 sXsltDisplayName +
                                 "' " +
                                 (eRequired == eDeclared ? "is XSLT " + eDeclared.getID ()
                                                         : "is an xsl:package, which requires XSLT " +
                                                           eRequired.getID ()));
    return false;
  }

  /**
   * Check if a stylesheet can be run as the expected XSLT version with the provided XSLT processor
   * capabilities. The expected version is the version the stylesheet is written for: the XSLT
   * processor must support at least this version, and the stylesheet may declare this or a lower
   * version, because a processor also runs older stylesheets (XSLT 1.0 with the backwards
   * compatible behaviour). An <code>xsl:package</code> requires at least XSLT 3.0, whatever version
   * it declares, because it was introduced in XSLT 3.0.
   *
   * @param aXSLTResource
   *        The stylesheet to check. May not be <code>null</code>.
   * @param eExpectedVersion
   *        The XSLT version the stylesheet is expected to have. May not be <code>null</code>.
   * @param eMaxProcessorVersion
   *        The highest XSLT version the XSLT processor supports. May not be <code>null</code>.
   * @return <code>null</code> if everything is fine, an error message otherwise.
   */
  @Nullable
  public static String getXsltVersionErrorMessage (@NonNull final IReadableResource aXSLTResource,
                                                   @NonNull final EXsltVersion eExpectedVersion,
                                                   @NonNull final EXsltVersion eMaxProcessorVersion)
  {
    if (!eExpectedVersion.isLE (eMaxProcessorVersion))
      return "The XSLT processor supports at most XSLT " +
             eMaxProcessorVersion.getID () +
             ", but XSLT " +
             eExpectedVersion.getID () +
             " is required";

    final DeclaredVersion aDeclaredVersion;
    try
    {
      aDeclaredVersion = _readDeclaredVersion (aXSLTResource);
    }
    catch (final IOException | XMLStreamException ex)
    {
      return "The XSLT version of the stylesheet '" +
             aXSLTResource.getResourceID () +
             "' cannot be read: " +
             ex.getMessage ();
    }
    final String sDeclaredVersion = aDeclaredVersion.version ();
    if (sDeclaredVersion == null)
      return "The XSLT stylesheet '" + aXSLTResource.getResourceID () + "' declares no XSLT version";

    final EXsltVersion eDeclared = EXsltVersion.getFromDeclaredVersionOrNull (sDeclaredVersion);
    if (eDeclared == null)
      return "The XSLT stylesheet '" +
             aXSLTResource.getResourceID () +
             "' declares the unsupported XSLT version '" +
             sDeclaredVersion +
             "'";

    if (!eDeclared.isLE (eExpectedVersion))
      return "The XSLT stylesheet '" +
             aXSLTResource.getResourceID () +
             "' declares XSLT " +
             eDeclared.getID () +
             ", but at most XSLT " +
             eExpectedVersion.getID () +
             " is expected";

    final EXsltVersion eRequired = _getRequiredVersion (eDeclared, aDeclaredVersion.isPackage ());
    if (!eRequired.isLE (eExpectedVersion))
      return "The XSLT stylesheet '" +
             aXSLTResource.getResourceID () +
             "' is an xsl:package, which requires XSLT " +
             eRequired.getID () +
             ", but at most XSLT " +
             eExpectedVersion.getID () +
             " is expected";
    return null;
  }
}
