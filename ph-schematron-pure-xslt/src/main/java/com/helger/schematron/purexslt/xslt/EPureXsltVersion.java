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
package com.helger.schematron.purexslt.xslt;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonempty;
import com.helger.base.id.IHasID;
import com.helger.base.lang.EnumHelper;
import com.helger.schematron.EXsltVersion;

/**
 * The XSLT language version that {@link PureXsltStylesheetGenerator} sets on the
 * {@code xsl:stylesheet/@version} attribute of the generated stylesheet. The default is
 * XSLT&nbsp;3.0, which gives access to {@code fn:path()} (used to populate the SVRL
 * {@code location} attribute) and other 3.0-only constructs.
 * <p>
 * {@link #XSLT_2_0} and {@link #XSLT_1_0} emit conformant fallbacks for the {@code location}
 * computation (a {@code phsch:path} {@code xsl:function} resp. recursive {@code phsch-path} mode
 * templates), so the generated scaffolding stays within the respective language version. Note that
 * the underlying processor here is Saxon-HE&nbsp;12, an XSLT&nbsp;3.0 engine: setting
 * {@code version="1.0"} / {@code "2.0"} only selects XSLT backwards-compatibility mode, not a true
 * 1.0/2.0 engine. Whether a schema actually runs under a lower version additionally depends on the
 * XPath used in its own {@code test} / {@code context} expressions, which are passed through
 * verbatim.
 *
 * @author Philip Helger
 * @since 10.0.0
 * @see EXsltVersion
 * @deprecated since 11.2.0 - use the general {@link EXsltVersion} of ph-schematron-api instead.
 */
@Deprecated (forRemoval = true, since = "11.2.0")
public enum EPureXsltVersion implements IHasID <String>
{
  XSLT_1_0 ("1.0"),
  XSLT_2_0 ("2.0"),
  XSLT_3_0 ("3.0");

  /**
   * The default version used when nothing is configured explicitly.
   */
  public static final EPureXsltVersion DEFAULT = XSLT_3_0;

  private final String m_sVersion;

  EPureXsltVersion (@NonNull @Nonempty final String sVersion)
  {
    m_sVersion = sVersion;
  }

  /**
   * @return The version string written to {@code xsl:stylesheet/@version}. Neither
   *         <code>null</code> nor empty.
   */
  @NonNull
  @Nonempty
  public String getID ()
  {
    return m_sVersion;
  }

  /**
   * @return Alias for {@link #getID()}. Neither <code>null</code> nor empty.
   */
  @NonNull
  @Nonempty
  public String getVersion ()
  {
    return m_sVersion;
  }

  /**
   * Check if this version is strictly lower (older) than the passed version. The ordering follows
   * the enum declaration order ({@link #XSLT_2_0} &lt; {@link #XSLT_3_0}).
   *
   * @param eOther
   *        The version to compare to. May not be <code>null</code>.
   * @return <code>true</code> if this version is strictly older than the passed one.
   */
  public boolean isLT (@NonNull final EPureXsltVersion eOther)
  {
    return ordinal () < eOther.ordinal ();
  }

  /**
   * Check if this version is lower than or equal to (not newer than) the passed version. The
   * ordering follows the enum declaration order ({@link #XSLT_2_0} &lt; {@link #XSLT_3_0}).
   *
   * @param eOther
   *        The version to compare to. May not be <code>null</code>.
   * @return <code>true</code> if this version is older than or equal to the passed one.
   */
  public boolean isLE (@NonNull final EPureXsltVersion eOther)
  {
    return ordinal () <= eOther.ordinal ();
  }

  /**
   * @return The matching general XSLT version. Never <code>null</code>.
   * @since 11.2.0
   */
  @NonNull
  public EXsltVersion getXsltVersion ()
  {
    return switch (this)
    {
      case XSLT_1_0 -> EXsltVersion.XSLT_1_0;
      case XSLT_2_0 -> EXsltVersion.XSLT_2_0;
      case XSLT_3_0 -> EXsltVersion.XSLT_3_0;
    };
  }

  /**
   * Get the pure XSLT version matching the provided general XSLT version.
   *
   * @param eXsltVersion
   *        The general XSLT version. May not be <code>null</code>.
   * @return The matching pure XSLT version. Never <code>null</code>.
   * @since 11.2.0
   */
  @NonNull
  public static EPureXsltVersion getFromXsltVersion (@NonNull final EXsltVersion eXsltVersion)
  {
    return switch (eXsltVersion)
    {
      case XSLT_1_0 -> XSLT_1_0;
      case XSLT_2_0 -> XSLT_2_0;
      case XSLT_3_0 -> XSLT_3_0;
    };
  }

  /**
   * Resolve an {@link EPureXsltVersion} from its version string (e.g. <code>"3.0"</code>).
   *
   * @param sVersion
   *        The version string to resolve. May be <code>null</code>.
   * @return The matching {@link EPureXsltVersion} or <code>null</code> if none matches.
   */
  @Nullable
  public static EPureXsltVersion getFromIDOrNull (@Nullable final String sVersion)
  {
    return EnumHelper.getFromIDOrNull (EPureXsltVersion.class, sVersion);
  }
}
