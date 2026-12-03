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

import java.io.InputStream;
import java.math.BigDecimal;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.helger.annotation.concurrent.Immutable;
import com.helger.base.string.StringHelper;
import com.helger.io.resource.IReadableResource;
import com.helger.schematron.CSchematron;
import com.helger.schematron.EXsltVersion;

/**
 * Helper to determine the XSLT version that a stylesheet declares. Only the root element is read.
 *
 * @author Philip Helger
 * @since 11.1.1
 */
@Immutable
public final class XsltStylesheetVersionHelper
{
  private static final Logger LOGGER = LoggerFactory.getLogger (XsltStylesheetVersionHelper.class);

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

  /**
   * Get the XSLT version that the provided stylesheet declares: the <code>version</code> attribute
   * of an <code>xsl:stylesheet</code> or <code>xsl:transform</code> root element, or the
   * <code>xsl:version</code> attribute of the root element of a simplified stylesheet.
   *
   * @param aXSLTResource
   *        The stylesheet to read. May not be <code>null</code>.
   * @return The declared version as provided in the stylesheet, or <code>null</code> if the resource
   *         cannot be read, is no XML or declares no version.
   */
  @Nullable
  public static String getDeclaredVersion (@NonNull final IReadableResource aXSLTResource)
  {
    try (final InputStream aIS = aXSLTResource.getInputStream ())
    {
      if (aIS == null)
        return null;

      final XMLStreamReader aReader = _createXMLInputFactory ().createXMLStreamReader (aIS);
      try
      {
        while (aReader.hasNext ())
          if (aReader.next () == XMLStreamConstants.START_ELEMENT)
          {
            final boolean bIsXsltRoot = CSchematron.NAMESPACE_URI_XSL.equals (aReader.getNamespaceURI ()) &&
                                        ("stylesheet".equals (aReader.getLocalName ()) ||
                                         "transform".equals (aReader.getLocalName ()));
            // A simplified stylesheet has the version in the XSLT namespace
            final String sVersion = bIsXsltRoot ? aReader.getAttributeValue (null, "version")
                                                : aReader.getAttributeValue (CSchematron.NAMESPACE_URI_XSL,
                                                                             "version");
            return StringHelper.trim (sVersion);
          }
      }
      finally
      {
        aReader.close ();
      }
    }
    catch (final Exception ex)
    {
      LOGGER.warn ("Failed to read the XSLT version of " + aXSLTResource + ": " + ex.getMessage ());
    }
    return null;
  }

  /**
   * Get the {@link EXsltVersion} of a declared version. The version is a decimal number, so e.g.
   * <code>2</code> and <code>2.0</code> are the same.
   *
   * @param sDeclaredVersion
   *        The declared version as in the stylesheet. May be <code>null</code>.
   * @return <code>null</code> if the version is <code>null</code>, no number or none of
   *         {@link EXsltVersion}.
   */
  @Nullable
  public static EXsltVersion getXsltVersionOfDeclaredVersion (@Nullable final String sDeclaredVersion)
  {
    if (StringHelper.isEmpty (sDeclaredVersion))
      return null;

    final BigDecimal aDeclared;
    try
    {
      aDeclared = new BigDecimal (sDeclaredVersion.trim ());
    }
    catch (final NumberFormatException ex)
    {
      return null;
    }
    for (final EXsltVersion e : EXsltVersion.values ())
      if (new BigDecimal (e.getID ()).compareTo (aDeclared) == 0)
        return e;
    return null;
  }

  /**
   * Check if a stylesheet can be run as the expected XSLT version with the provided XSLT processor
   * capabilities. A stylesheet may declare a lower version than expected, because a processor also
   * runs older stylesheets (XSLT 1.0 with the backwards compatible behaviour).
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

    final String sDeclaredVersion = getDeclaredVersion (aXSLTResource);
    if (sDeclaredVersion == null)
      return "The XSLT stylesheet '" + aXSLTResource.getResourceID () + "' declares no XSLT version";

    final EXsltVersion eDeclared = getXsltVersionOfDeclaredVersion (sDeclaredVersion);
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
    return null;
  }
}
