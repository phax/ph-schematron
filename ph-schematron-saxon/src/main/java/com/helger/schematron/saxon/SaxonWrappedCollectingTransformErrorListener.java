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

import javax.xml.transform.TransformerException;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.diagnostics.error.list.ErrorList;
import com.helger.xml.transform.WrappedCollectingTransformErrorListener;

import net.sf.saxon.om.StructuredQName;
import net.sf.saxon.trans.XPathException;

/**
 * A special {@link WrappedCollectingTransformErrorListener} that uses the error code of Saxon (e.g.
 * <code>SXWN9000</code> or <code>XTDE0820</code>) as the error ID of the created
 * {@link com.helger.xml.transform.TransformError}, if Saxon provides one. Otherwise the default
 * error ID of ph-commons is used (e.g.
 * {@link com.helger.xml.transform.TransformError#ERROR_ID_TRANSFORMATION_WARNING}).
 * <p>
 * Only use this listener together with the {@link SaxonXsltProcessor}. For other XSLT processors
 * (e.g. phoxtrot) use the generic {@link WrappedCollectingTransformErrorListener}.
 * </p>
 *
 * @author Philip Helger
 * @since 11.2.3
 */
@NotThreadSafe
public class SaxonWrappedCollectingTransformErrorListener extends WrappedCollectingTransformErrorListener
{
  /**
   * Constructor with an existing error list.
   *
   * @param aErrorList
   *        The error list to use. May not be <code>null</code>.
   */
  public SaxonWrappedCollectingTransformErrorListener (@NonNull final ErrorList aErrorList)
  {
    super (aErrorList);
  }

  /**
   * Get the Saxon error code of the provided exception.
   *
   * @param ex
   *        The exception to check. May be <code>null</code>.
   * @return The local name of the Saxon error code (e.g. <code>SXWN9000</code>) or
   *         <code>null</code> if the exception is no Saxon {@link XPathException} or has no error
   *         code.
   */
  @Nullable
  public static String getSaxonErrorCodeOrNull (@Nullable final TransformerException ex)
  {
    if (ex instanceof final XPathException aXPathEx)
    {
      final StructuredQName aErrorCode = aXPathEx.getErrorCodeQName ();
      if (aErrorCode != null)
        return aErrorCode.getLocalPart ();
    }
    return null;
  }

  @Override
  @Nullable
  protected String getErrorID (@NonNull final TransformerException ex, @NonNull final String sDefaultErrorID)
  {
    final String sSaxonErrorCode = getSaxonErrorCodeOrNull (ex);
    return sSaxonErrorCode != null ? sSaxonErrorCode : sDefaultErrorID;
  }
}
