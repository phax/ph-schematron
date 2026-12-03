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
package com.helger.schematron;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonempty;
import com.helger.base.id.IHasID;
import com.helger.base.lang.EnumHelper;

/**
 * The XSLT language versions. This is the version of an XSLT stylesheet as given by its
 * {@code xsl:stylesheet/@version} attribute, independent of the engine that created the stylesheet
 * or the XSLT processor that runs it. For a prebuilt XSLT the version is part of the stylesheet
 * itself; for a pure XSLT stylesheet it is the version that the generator emits.
 *
 * @author Philip Helger
 * @since 11.1.1
 */
public enum EXsltVersion implements IHasID <String>
{
  XSLT_1_0 ("1.0"),
  XSLT_2_0 ("2.0"),
  XSLT_3_0 ("3.0");

  private final String m_sVersion;

  EXsltVersion (@NonNull @Nonempty final String sVersion)
  {
    m_sVersion = sVersion;
  }

  /**
   * @return The version string as used in {@code xsl:stylesheet/@version}. Neither
   *         <code>null</code> nor empty.
   */
  @NonNull
  @Nonempty
  public String getID ()
  {
    return m_sVersion;
  }

  /**
   * Check if this version is strictly lower (older) than the passed version. The ordering follows
   * the enum declaration order ({@link #XSLT_1_0} &lt; {@link #XSLT_2_0} &lt; {@link #XSLT_3_0}).
   *
   * @param eOther
   *        The version to compare to. May not be <code>null</code>.
   * @return <code>true</code> if this version is strictly older than the passed one.
   */
  public boolean isLT (@NonNull final EXsltVersion eOther)
  {
    return ordinal () < eOther.ordinal ();
  }

  /**
   * Check if this version is lower than or equal to (not newer than) the passed version. The
   * ordering follows the enum declaration order.
   *
   * @param eOther
   *        The version to compare to. May not be <code>null</code>.
   * @return <code>true</code> if this version is older than or equal to the passed one.
   */
  public boolean isLE (@NonNull final EXsltVersion eOther)
  {
    return ordinal () <= eOther.ordinal ();
  }

  /**
   * Resolve an {@link EXsltVersion} from its version string (e.g. <code>"3.0"</code>).
   *
   * @param sVersion
   *        The version string to resolve. May be <code>null</code>.
   * @return The matching {@link EXsltVersion} or <code>null</code> if none matches.
   */
  @Nullable
  public static EXsltVersion getFromIDOrNull (@Nullable final String sVersion)
  {
    return EnumHelper.getFromIDOrNull (EXsltVersion.class, sVersion);
  }
}
