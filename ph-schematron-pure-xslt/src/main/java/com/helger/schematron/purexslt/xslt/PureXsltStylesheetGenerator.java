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

import javax.xml.XMLConstants;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.helger.annotation.concurrent.Immutable;
import com.helger.base.string.StringHelper;
import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.CommonsHashMap;
import com.helger.collection.commons.CommonsHashSet;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsMap;
import com.helger.collection.commons.ICommonsSet;
import com.helger.schematron.CSchematron;
import com.helger.schematron.CSchematronVersion;
import com.helger.schematron.EXsltVersion;
import com.helger.schematron.api.xslt.CSchematronLocationFunctions;
import com.helger.schematron.model.PSActive;
import com.helger.schematron.model.PSAssertReport;
import com.helger.schematron.model.PSDiagnostic;
import com.helger.schematron.model.PSDiagnostics;
import com.helger.schematron.model.PSDir;
import com.helger.schematron.model.PSEmph;
import com.helger.schematron.model.PSLet;
import com.helger.schematron.model.PSLinkableGroup;
import com.helger.schematron.model.PSNS;
import com.helger.schematron.model.PSName;
import com.helger.schematron.model.PSPattern;
import com.helger.schematron.model.PSPhase;
import com.helger.schematron.model.PSProperties;
import com.helger.schematron.model.PSProperty;
import com.helger.schematron.model.PSRichGroup;
import com.helger.schematron.model.PSRule;
import com.helger.schematron.model.PSSchema;
import com.helger.schematron.model.PSSpan;
import com.helger.schematron.model.PSValueOf;
import com.helger.schematron.svrl.CSVRL;
import com.helger.xml.XMLFactory;
import com.helger.xml.microdom.IMicroCDATA;
import com.helger.xml.microdom.IMicroElement;
import com.helger.xml.microdom.IMicroNode;
import com.helger.xml.microdom.IMicroText;

/**
 * Generates an XSLT 3.0 stylesheet from a parsed {@link PSSchema} that, when applied to an XML
 * instance, produces SVRL output. The result is a {@link Document} so that downstream consumers can
 * feed it directly to Saxon's {@code XsltCompiler} via {@link javax.xml.transform.dom.DOMSource}
 * (no intermediate serialize-then-parse round trip).
 * <p>
 * <b>Supported scope:</b> {@code <sch:ns>}, {@code <sch:pattern>}, {@code <sch:rule context>},
 * {@code <sch:assert test>}, {@code <sch:report test>}, {@code <sch:value-of select>} and
 * {@code <sch:name path>} interpolation in message text, rich-text spans ({@code <sch:emph>},
 * {@code <sch:dir>}, {@code <sch:span>}) emitted as their SVRL counterparts, {@code <sch:phase>} /
 * {@code <sch:active>} phase selection (including {@code #ALL} and {@code #DEFAULT}),
 * {@code <sch:let>} variable bindings at schema/phase/pattern/rule scope, {@code <sch:diagnostic>}
 * references on asserts and reports, {@code <sch:property>} references emitted as
 * {@code <svrl:property-reference>}, the {@code role} / {@code see} / {@code icon} / {@code fpi}
 * attributes on rules / asserts / reports / diagnostic-references, and pass-through of all foreign
 * elements (XSLT and non-XSLT) declared at schema level. Abstract patterns / {@code <sch:extends>}
 * / {@code <sch:include>} are expected to be expanded by a preprocessor before this generator runs.
 *
 * @author Philip Helger
 * @since 10.0.0
 */
@Immutable
public final class PureXsltStylesheetGenerator
{
  public static final String XSLT_NS = "http://www.w3.org/1999/XSL/Transform";
  public static final String XSLT_PREFIX = "xsl";
  public static final String SVRL_PREFIX = "svrl";

  /**
   * Namespace and prefix of the helper function that is generated for XSLT&nbsp;2.x output to
   * populate the SVRL {@code location} attribute (a stand-in for the XPath&nbsp;3.0
   * {@code fn:path()}). Not emitted for XSLT&nbsp;3.0 (which uses {@code fn:path()}) or
   * XSLT&nbsp;1.0 (which has no {@code xsl:function} and uses {@link #PATH_MODE} instead).
   */
  public static final String PATH_FUNC_NS = CSchematronLocationFunctions.NAMESPACE_URI;
  public static final String PATH_FUNC_PREFIX = CSchematronLocationFunctions.DEFAULT_PREFIX;

  /**
   * The XSLT mode name used for the recursive {@code location}-computing templates that are
   * generated for XSLT&nbsp;1.0 output, where neither {@code fn:path()} nor {@code xsl:function} is
   * available.
   */
  public static final String PATH_MODE = "phsch-path";

  /**
   * The XPath expression for the {@code documents} attribute of {@code svrl:active-pattern}: the
   * URI of the validated document, or the empty string if it is unknown. Requires XPath&nbsp;2.0.
   */
  private static final String DOCUMENTS_SELECT = "string((document-uri(/), base-uri(/))[1])";

  private static final Logger LOGGER = LoggerFactory.getLogger (PureXsltStylesheetGenerator.class);

  private PureXsltStylesheetGenerator ()
  {}

  /**
   * Generate a stylesheet at the default XSLT version ({@link EXsltVersion#DEFAULT}) from the
   * passed Schematron schema, processing all patterns.
   *
   * @param aSchema
   *        The parsed schema. May not be <code>null</code>.
   * @return An in-memory XSLT stylesheet document. Never <code>null</code>.
   */
  @NonNull
  public static Document generate (@NonNull final PSSchema aSchema)
  {
    return generate (aSchema, null, EXsltVersion.DEFAULT);
  }

  /**
   * Generate a stylesheet at the default XSLT version ({@link EXsltVersion#DEFAULT}) from the
   * passed Schematron schema, restricted to the patterns activated by the named phase.
   *
   * @param aSchema
   *        The parsed schema. May not be <code>null</code>.
   * @param sPhase
   *        The phase to evaluate. May be <code>null</code>, empty or {@link CSchematron#PHASE_ALL}
   *        (process all patterns), {@link CSchematron#PHASE_DEFAULT} (use
   *        {@link PSSchema#getDefaultPhase()}), or a specific phase id.
   * @return An in-memory XSLT stylesheet document. Never <code>null</code>.
   */
  @NonNull
  public static Document generate (@NonNull final PSSchema aSchema, @Nullable final String sPhase)
  {
    return generate (aSchema, sPhase, EXsltVersion.DEFAULT);
  }

  /**
   * Resolve the special phase tokens {@code null} / empty / {@code #ALL} / {@code #DEFAULT} against
   * the schema.
   *
   * @return either {@code null} (meaning "all patterns active") or a concrete phase id.
   */
  @Nullable
  private static String _resolvePhase (@NonNull final PSSchema aSchema, @Nullable final String sPhase)
  {
    if (StringHelper.isEmpty (sPhase))
      return CSchematron.PHASE_ALL;

    if (CSchematron.PHASE_DEFAULT.equals (sPhase))
    {
      final String sDefault = aSchema.getDefaultPhase ();
      if (StringHelper.isEmpty (sDefault))
        return null;

      return sDefault;
    }

    return sPhase;
  }

  /*
   * Return the concrete (non-abstract) patterns active in the given resolved phase id. A {@code
   * null} phase means all concrete patterns are active.
   */
  @NonNull
  private static ICommonsList <PSPattern> _resolveActivePatterns (@NonNull final PSSchema aSchema,
                                                                  @Nullable final String sResolvedPhase)
  {
    final ICommonsList <PSPattern> ret = new CommonsArrayList <> ();
    final ICommonsSet <String> aAllowedIDs;
    if (StringHelper.isEmpty (sResolvedPhase) || CSchematron.PHASE_ALL.equals (sResolvedPhase))
    {
      aAllowedIDs = null;
    }
    else
    {
      final PSPhase aPhase = aSchema.getPhaseOfID (sResolvedPhase);
      if (aPhase == null)
      {
        LOGGER.warn ("Phase '" + sResolvedPhase + "' is not defined in the schema; processing zero patterns");
        return ret;
      }
      aAllowedIDs = new CommonsHashSet <> ();
      for (final PSActive aActive : aPhase.getAllActives ())
        if (StringHelper.isNotEmpty (aActive.getPattern ()))
          aAllowedIDs.add (aActive.getPattern ());
    }

    for (final PSPattern aPattern : aSchema.getAllPatterns ())
    {
      if (aPattern.isAbstract ())
      {
        LOGGER.warn ("Skipping abstract pattern '" +
                     aPattern.getID () +
                     "' - abstract patterns are not yet supported in the Saxon-native engine");
      }
      else
      {
        if (aAllowedIDs == null || aAllowedIDs.contains (aPattern.getID ()))
          ret.add (aPattern);
      }
    }
    return ret;
  }

  /**
   * Declare {@code xmlns:xsl}, {@code xmlns:svrl} and one {@code xmlns:<prefix>} per
   * {@code <sch:ns>} on the stylesheet root. Required so Saxon can resolve prefixes that occur only
   * inside XPath attribute values (e.g. {@code test="my:func(.)"}).
   */
  private static void _declareNamespacesOnStylesheet (@NonNull final Element aStylesheet,
                                                      @NonNull final PSSchema aSchema)
  {
    aStylesheet.setAttributeNS (XMLConstants.XMLNS_ATTRIBUTE_NS_URI,
                                XMLConstants.XMLNS_ATTRIBUTE + ":" + XSLT_PREFIX,
                                XSLT_NS);
    aStylesheet.setAttributeNS (XMLConstants.XMLNS_ATTRIBUTE_NS_URI,
                                XMLConstants.XMLNS_ATTRIBUTE + ":" + SVRL_PREFIX,
                                CSVRL.SVRL_NAMESPACE_URI);

    final ICommonsSet <String> aAlreadyDeclared = new CommonsHashSet <> ();
    aAlreadyDeclared.add (XSLT_PREFIX);
    aAlreadyDeclared.add (SVRL_PREFIX);
    for (final PSNS aNS : aSchema.getAllNSs ())
    {
      final String sPrefix = aNS.getPrefix ();
      final String sURI = aNS.getUri ();
      if (StringHelper.isNotEmpty (sPrefix) && StringHelper.isNotEmpty (sURI) && aAlreadyDeclared.add (sPrefix))
        aStylesheet.setAttributeNS (XMLConstants.XMLNS_ATTRIBUTE_NS_URI,
                                    XMLConstants.XMLNS_ATTRIBUTE + ":" + sPrefix,
                                    sURI);
    }
  }

  /**
   * Recursively materialize the given Micro-DOM subtree as a DOM child of {@code aDomParent}. Used
   * to graft schema-level {@code <xsl:*>} foreign elements (which the {@link PSSchema} stores as
   * {@link IMicroElement}) into the DOM stylesheet without going through a serialize-and-reparse
   * round trip. Honors XSLT/SVRL prefix conventions on element names so the result serializes
   * cleanly.
   */
  private static void _appendMicroAsDom (@NonNull final Element aDomParent, @NonNull final IMicroElement aSrc)
  {
    final Document aDoc = aDomParent.getOwnerDocument ();
    final String sNS = aSrc.getNamespaceURI ();
    final String sLocal = aSrc.getLocalName ();
    final Element aDomElem;
    if (StringHelper.isEmpty (sNS))
      aDomElem = aDoc.createElement (sLocal);
    else
    {
      final String sQName;
      if (XSLT_NS.equals (sNS))
        sQName = XSLT_PREFIX + ":" + sLocal;
      else
        if (CSVRL.SVRL_NAMESPACE_URI.equals (sNS))
          sQName = SVRL_PREFIX + ":" + sLocal;
        else
          sQName = sLocal;
      aDomElem = aDoc.createElementNS (sNS, sQName);
    }
    aDomParent.appendChild (aDomElem);

    aSrc.forAllAttributes ((sAttrNS, sAttrName, sAttrValue) -> {
      if (StringHelper.isEmpty (sAttrNS))
        aDomElem.setAttribute (sAttrName, sAttrValue);
      else
        aDomElem.setAttributeNS (sAttrNS, sAttrName, sAttrValue);
    });

    final ICommonsList <IMicroNode> aChildren = aSrc.getAllChildren ();
    if (aChildren != null)
      for (final IMicroNode aChild : aChildren)
      {
        switch (aChild)
        {
          case final IMicroElement aChildElem -> _appendMicroAsDom (aDomElem, aChildElem);
          case final IMicroText aText -> aDomElem.appendChild (aDoc.createTextNode (aText.getData ().toString ()));
          case final IMicroCDATA aCDATA -> aDomElem.appendChild (aDoc.createCDATASection (aCDATA.getData ()
                                                                                                .toString ()));
          default -> LOGGER.warn ("Skipping unsupported foreign node " + aChild.getClass ().getSimpleName ());
        }
      }
  }

  /**
   * Copy every schema-level foreign element into the generated stylesheet root. XSLT-namespace
   * elements (e.g. {@code <xsl:function>}, {@code <xsl:variable>}, {@code <xsl:key>}) are
   * interpreted by Saxon as top-level XSLT declarations; non-XSLT vendor extensions are preserved
   * verbatim — Saxon ignores anything it does not recognize at stylesheet level.
   */
  private static void _appendForeignElements (@NonNull final Element aStylesheet,
                                              @NonNull final ICommonsList <IMicroElement> aForeignElements)
  {
    for (final IMicroElement aForeign : aForeignElements)
      _appendMicroAsDom (aStylesheet, aForeign);
  }

  /**
   * Append a new element in the XSLT namespace (with the {@code xsl:} prefix) as the last child of
   * {@code aParent}.
   */
  @NonNull
  private static Element _addXsltChild (@NonNull final Element aParent, @NonNull final String sLocalName)
  {
    final Element aChild = aParent.getOwnerDocument ().createElementNS (XSLT_NS, XSLT_PREFIX + ":" + sLocalName);
    aParent.appendChild (aChild);
    return aChild;
  }

  /**
   * Append one {@code <xsl:variable name="..." select="..."/>} per {@link PSLet}. Used to bind
   * Schematron {@code <sch:let>} variables at whichever XSLT scope (stylesheet root for
   * schema/phase, rule template for pattern/rule) the parent element represents.
   */
  private static void _appendLetsAsXsltVariables (@NonNull final Element aParent,
                                                  @NonNull final ICommonsList <PSLet> aLets)
  {
    for (final PSLet aLet : aLets)
    {
      if (StringHelper.isEmpty (aLet.getName ()))
      {
        LOGGER.warn ("Skipping <sch:let> with empty name attribute");
        continue;
      }
      final Element aVar = _addXsltChild (aParent, "variable");
      aVar.setAttribute ("name", aLet.getName ());
      // Preference: select attribute wins (one-liner expression form). If the let has body
      // elements (XSLT sequence constructor form preserved by PSReader's
      // preserveLetBodyElements flag), copy them as the variable body instead.
      if (StringHelper.isNotEmpty (aLet.getValue ()))
        aVar.setAttribute ("select", aLet.getValue ());
      else
        if (aLet.hasBodyElements ())
          for (final IMicroElement aBody : aLet.getAllBodyElements ())
            _appendMicroAsDom (aVar, aBody);
    }
  }

  /**
   * Register the names of lets that become global variables, and fail on a name that is already
   * defined: ISO/IEC 19757-3 (5.4.7, 7.2) allows one definition only in scope, and all these lets
   * share the global scope of the generated XSLT.
   *
   * @param aLets
   *        The lets to register. May not be <code>null</code>.
   * @param sOwner
   *        The description of the element that declares them, for the error message. May not be
   *        <code>null</code>.
   * @param aNames
   *        The names registered so far with their owner. Modified. May not be <code>null</code>.
   * @throws IllegalArgumentException
   *         If a name is defined twice
   */
  private static void _registerGlobalLetNames (@NonNull final ICommonsList <PSLet> aLets,
                                               @NonNull final String sOwner,
                                               @NonNull final ICommonsMap <String, String> aNames)
  {
    for (final PSLet aLet : aLets)
      if (StringHelper.isNotEmpty (aLet.getName ()))
      {
        final String sPrevOwner = aNames.get (aLet.getName ());
        if (sPrevOwner != null)
          throw new IllegalArgumentException ("The variable '" +
                                              aLet.getName () +
                                              "' is defined in " +
                                              sPrevOwner +
                                              " and in " +
                                              sOwner +
                                              "; pattern lets are global variables of the generated XSLT, so their names must be unique");
        aNames.put (aLet.getName (), sOwner);
      }
  }

  @NonNull
  private static String _getModeName (final int nPatternIdx)
  {
    return "M" + nPatternIdx;
  }

  /**
   * Append a new element in the SVRL namespace (with the {@code svrl:} prefix) as the last child of
   * {@code aParent}.
   */
  @NonNull
  private static Element _addSvrlChild (@NonNull final Element aParent, @NonNull final String sLocalName)
  {
    final Element aChild = aParent.getOwnerDocument ()
                                  .createElementNS (CSVRL.SVRL_NAMESPACE_URI, SVRL_PREFIX + ":" + sLocalName);
    aParent.appendChild (aChild);
    return aChild;
  }

  private static void _appendRootTemplate (@NonNull final Element aStylesheet,
                                           @NonNull final PSSchema aSchema,
                                           @NonNull final ICommonsList <PSPattern> aActivePatterns,
                                           @Nullable final String sResolvedPhase,
                                           @NonNull final EXsltVersion eVersion)
  {
    final Element aTemplate = _addXsltChild (aStylesheet, "template");
    aTemplate.setAttribute ("match", "/");

    final Element aSchemaOutput = _addSvrlChild (aTemplate, "schematron-output");
    if (StringHelper.isNotEmpty (aSchema.getSchemaVersion ()))
      aSchemaOutput.setAttribute ("schemaVersion", aSchema.getSchemaVersion ());
    if (StringHelper.isNotEmpty (sResolvedPhase))
      aSchemaOutput.setAttribute ("phase", sResolvedPhase);

    // <svrl:ns-prefix-in-attribute-values> per <sch:ns>
    for (final PSNS aNS : aSchema.getAllNSs ())
    {
      if (StringHelper.isEmpty (aNS.getPrefix ()) || StringHelper.isEmpty (aNS.getUri ()))
        continue;
      final Element aSvrlNS = _addSvrlChild (aSchemaOutput, "ns-prefix-in-attribute-values");
      aSvrlNS.setAttribute ("prefix", aNS.getPrefix ());
      aSvrlNS.setAttribute ("uri", aNS.getUri ());
    }

    // Per pattern: <svrl:active-pattern/> + <xsl:apply-templates select="/" mode="M{idx}"/>
    int nPatternIdx = 0;
    for (final PSPattern aPattern : aActivePatterns)
    {
      final Element aActive = _addSvrlChild (aSchemaOutput, "active-pattern");
      if (StringHelper.isNotEmpty (aPattern.getID ()))
        aActive.setAttribute ("id", aPattern.getID ());
      if (StringHelper.isNotEmpty (aPattern.getRole ()))
        aActive.setAttribute ("role", _escapeAttrValue (aPattern.getRole ()));
      // The URI of the validated document, like the ISO Schematron XSLT and SchXslt do. XSLT 1.0
      // has
      // no function for it.
      if (!eVersion.isLT (EXsltVersion.XSLT_2_0))
      {
        final Element aDocIf = _addXsltChild (aActive, "if");
        aDocIf.setAttribute ("test", DOCUMENTS_SELECT);
        final Element aDocAttr = _addXsltChild (aDocIf, "attribute");
        aDocAttr.setAttribute ("name", "documents");
        aDocAttr.setAttribute ("select", DOCUMENTS_SELECT);
      }

      final Element aApply = _addXsltChild (aSchemaOutput, "apply-templates");
      aApply.setAttribute ("select", "/");
      aApply.setAttribute ("mode", _getModeName (nPatternIdx));
      nPatternIdx++;
    }
  }

  /**
   * Append an {@code <xsl:value-of select="...">} for a {@link PSValueOf}. {@code null} or empty
   * select is silently skipped (the source already produces a Schematron read warning).
   */
  private static void _appendValueOf (@NonNull final Element aParent, @NonNull final PSValueOf aValueOf)
  {
    final String sSelect = aValueOf.getSelect ();
    if (StringHelper.isEmpty (sSelect))
      return;
    final Element aVO = _addXsltChild (aParent, "value-of");
    aVO.setAttribute ("select", sSelect);
  }

  /**
   * Append an {@code <xsl:value-of select="name(...)" />} for a {@link PSName}. With no
   * {@code path} the select is just {@code name()}.
   */
  private static void _appendName (@NonNull final Element aParent, @NonNull final PSName aName)
  {
    final Element aVO = _addXsltChild (aParent, "value-of");
    final String sPath = aName.getPath ();
    aVO.setAttribute ("select", StringHelper.isEmpty (sPath) ? "name()" : "name(" + sPath + ")");
  }

  /**
   * Translate a {@link PSEmph} / {@link PSDir} / {@link PSSpan} rich-text span into its SVRL
   * counterpart ({@code <svrl:emph>} / {@code <svrl:dir>} / {@code <svrl:span>}) preserving
   * attributes and recursively translating mixed content. SchXslt2 emits the same shape.
   */
  private static void _appendRichTextSpan (@NonNull final Element aParent, @NonNull final Object aSpan)
  {
    switch (aSpan)
    {
      case final PSEmph aEmph ->
      {
        final Element aOut = _addSvrlChild (aParent, "emph");
        for (final Object aPiece : aEmph.getAllContentElements ())
          _appendRichTextPiece (aOut, aPiece);
      }
      case final PSDir aDir ->
      {
        final Element aOut = _addSvrlChild (aParent, "dir");
        if (aDir.getValue () != null)
          aOut.setAttribute ("dir", aDir.getValue ().getID ());
        for (final Object aPiece : aDir.getAllContentElements ())
          _appendRichTextPiece (aOut, aPiece);
      }
      case final PSSpan aSp ->
      {
        final Element aOut = _addSvrlChild (aParent, "span");
        if (StringHelper.isNotEmpty (aSp.getClazz ()))
          aOut.setAttribute ("class", _escapeAttrValue (aSp.getClazz ()));
        for (final Object aPiece : aSp.getAllContentElements ())
          _appendRichTextPiece (aOut, aPiece);
      }
      default ->
      {
        // Ignore
      }
    }
  }

  /**
   * Append a single mixed-content piece (text, {@code <sch:value-of>}, {@code <sch:name>},
   * {@code <sch:emph>}, {@code <sch:dir>}, {@code <sch:span>}, or a foreign micro-element) onto the
   * supplied parent. Shared by assert/report message content, diagnostic content and the recursive
   * content of rich-text spans.
   */
  private static void _appendRichTextPiece (@NonNull final Element aParent, @NonNull final Object aPiece)
  {
    switch (aPiece)
    {
      case final String sText -> aParent.appendChild (aParent.getOwnerDocument ().createTextNode (sText));
      case final PSValueOf aValueOf -> _appendValueOf (aParent, aValueOf);
      case final PSName aName -> _appendName (aParent, aName);
      case final PSEmph aEmph -> _appendRichTextSpan (aParent, aEmph);
      case final PSDir aDir -> _appendRichTextSpan (aParent, aDir);
      case final PSSpan aSp -> _appendRichTextSpan (aParent, aSp);
      case final IMicroElement aForeign -> _appendMicroAsDom (aParent, aForeign);
      default -> LOGGER.warn ("Skipping unsupported rich-text content of type " + aPiece.getClass ().getSimpleName ());
    }
  }

  /**
   * Walk the mixed content of a {@link PSDiagnostic} in source order, emitting plain text,
   * {@code <xsl:value-of>} for {@link PSValueOf} / {@link PSName} pieces, and SVRL rich-text spans
   * for {@link PSEmph} / {@link PSDir} / {@link PSSpan}.
   */
  private static void _appendDiagnosticContent (@NonNull final Element aSvrlRef, @NonNull final PSDiagnostic aDiag)
  {
    for (final var aPiece : aDiag.getAllContentElements ())
      _appendRichTextPiece (aSvrlRef, aPiece);
  }

  /**
   * Walk the mixed content of a {@link PSProperty} in source order. The content model matches
   * {@link PSDiagnostic}; reuses {@link #_appendRichTextPiece}.
   */
  private static void _appendPropertyContent (@NonNull final Element aSvrlText, @NonNull final PSProperty aProp)
  {
    for (final var aPiece : aProp.getAllContentElements ())
      _appendRichTextPiece (aSvrlText, aPiece);
  }

  /**
   * @return A map from diagnostic ID to diagnostic, or <code>null</code> if the schema has no
   *         diagnostics container. For duplicate IDs the first diagnostic wins, like in
   *         {@link PSDiagnostics#getDiagnosticOfID(String)}.
   */
  @Nullable
  private static ICommonsMap <String, PSDiagnostic> _getDiagnosticsByID (@Nullable final PSDiagnostics aDiagnostics)
  {
    if (aDiagnostics == null)
      return null;

    final ICommonsMap <String, PSDiagnostic> ret = new CommonsHashMap <> ();
    for (final PSDiagnostic aDiag : aDiagnostics.getAllDiagnostics ())
      if (StringHelper.isNotEmpty (aDiag.getID ()) && !ret.containsKey (aDiag.getID ()))
        ret.put (aDiag.getID (), aDiag);
    return ret;
  }

  /**
   * @return A map from property ID to property, or <code>null</code> if the schema has no
   *         properties container. For duplicate IDs the first property wins, like in
   *         {@link PSProperties#getPropertyOfID(String)}.
   */
  @Nullable
  private static ICommonsMap <String, PSProperty> _getPropertiesByID (@Nullable final PSProperties aProperties)
  {
    if (aProperties == null)
      return null;

    final ICommonsMap <String, PSProperty> ret = new CommonsHashMap <> ();
    for (final PSProperty aProp : aProperties.getAllProperties ())
      if (StringHelper.isNotEmpty (aProp.getID ()) && !ret.containsKey (aProp.getID ()))
        ret.put (aProp.getID (), aProp);
    return ret;
  }

  /**
   * Emit one {@code <svrl:diagnostic-reference diagnostic="id">} per id in the assert/report's
   * {@code diagnostics} attribute. The reference's text content is the resolved diagnostic's mixed
   * content (text + value-of + name) - interpolated the same way as assert/report messages.
   */
  private static void _appendDiagnosticReferences (@NonNull final Element aSvrlParent,
                                                   @NonNull final PSAssertReport aAR,
                                                   @Nullable final ICommonsMap <String, PSDiagnostic> aDiagnostics)
  {
    final ICommonsList <String> aIDs = aAR.getAllDiagnostics ();
    if (aIDs == null || aIDs.isEmpty ())
      return;

    if (aDiagnostics == null)
    {
      LOGGER.warn ("Assert/report references diagnostics " +
                   aIDs +
                   " but the schema has no <sch:diagnostics> container");
      return;
    }

    for (final String sID : aIDs)
    {
      final PSDiagnostic aDiag = aDiagnostics.get (sID);
      if (aDiag == null)
      {
        LOGGER.warn ("Diagnostic id '" + sID + "' referenced by an assert/report is not defined");
        continue;
      }
      final Element aRef = _addSvrlChild (aSvrlParent, "diagnostic-reference");
      aRef.setAttribute ("diagnostic", sID);
      // Wrap the diagnostic content in <svrl:text>. The SVRL XSD permits both mixed content
      // directly and a single optional <svrl:text> child, but only the latter is round-trippable
      // through the SVRL JAXB binding (rich-text spans are typed children of <svrl:text> only).
      // SchXslt2 takes the same approach.
      final Element aText = _addSvrlChild (aRef, "text");
      // Per ISO/IEC 19757-3 Annex D, see/icon/fpi live on the <text> child (human-text), not on
      // <diagnostic-reference>.
      _appendRichAttrs (aText, aDiag.getRich ());
      _appendDiagnosticContent (aText, aDiag);
    }
  }

  /**
   * Escape an unparsed string for use as a literal attribute value on a literal result element. In
   * XSLT, attribute values on LREs are attribute value templates: curly braces are interpreted as
   * embedded XPath expressions. Doubling the braces is the documented way to emit literal braces.
   * Verbatim schema content (test expressions, context paths, ids, flags) frequently contains regex
   * quantifiers like {@code {4}}; without this escaping Saxon would evaluate them at runtime.
   */
  @NonNull
  private static String _escapeAttrValue (@NonNull final String sValue)
  {
    if (sValue.indexOf ('{') < 0 && sValue.indexOf ('}') < 0)
      return sValue;
    return sValue.replace ("{", "{{").replace ("}", "}}");
  }

  /**
   * Walk the mixed message content of an assert/report in source order. Text becomes literal text,
   * {@link PSValueOf} / {@link PSName} expand to {@code <xsl:value-of>}, and {@link PSEmph} /
   * {@link PSDir} / {@link PSSpan} are emitted as their SVRL counterparts. Delegates to the shared
   * piece walker so diagnostic / property content use the same logic.
   */
  private static void _appendMessageContent (@NonNull final Element aTextElement, @NonNull final PSAssertReport aAR)
  {
    for (final var aPiece : aAR.getAllContentElements ())
      _appendRichTextPiece (aTextElement, aPiece);
  }

  /**
   * Emit the {@code role} attribute (from the source's {@link PSLinkableGroup}) on the supplied
   * SVRL element. Per ISO/IEC 19757-3 Annex D, {@code role} is allowed on
   * {@code <svrl:fired-rule>}, {@code <svrl:failed-assert>} and {@code <svrl:successful-report>}.
   */
  private static void _appendRoleAttr (@NonNull final Element aSvrlOut, @Nullable final PSLinkableGroup aLinkable)
  {
    if (aLinkable != null && StringHelper.isNotEmpty (aLinkable.getRole ()))
      aSvrlOut.setAttribute ("role", _escapeAttrValue (aLinkable.getRole ()));
  }

  /**
   * Emit {@code see}, {@code icon}, {@code fpi}, {@code xml:lang} and {@code xml:space} attributes
   * (from the source's {@link PSRichGroup}) on the supplied SVRL element. Per ISO/IEC 19757-3 Annex
   * D these attributes belong on {@code <svrl:text>} (the {@code human-text} production) and on
   * {@code <svrl:diagnostic-reference>}, not on the surrounding failed-assert / successful-report /
   * fired-rule.
   */
  private static void _appendRichAttrs (@NonNull final Element aSvrlOut, @Nullable final PSRichGroup aRich)
  {
    if (aRich == null)
      return;
    if (StringHelper.isNotEmpty (aRich.getSee ()))
      aSvrlOut.setAttribute ("see", _escapeAttrValue (aRich.getSee ()));
    if (StringHelper.isNotEmpty (aRich.getIcon ()))
      aSvrlOut.setAttribute ("icon", _escapeAttrValue (aRich.getIcon ()));
    if (StringHelper.isNotEmpty (aRich.getFPI ()))
      aSvrlOut.setAttribute ("fpi", _escapeAttrValue (aRich.getFPI ()));
    if (StringHelper.isNotEmpty (aRich.getXmlLang ()))
      aSvrlOut.setAttributeNS (XMLConstants.XML_NS_URI, "xml:lang", aRich.getXmlLang ());
    if (aRich.getXmlSpace () != null)
      aSvrlOut.setAttributeNS (XMLConstants.XML_NS_URI, "xml:space", aRich.getXmlSpace ().getID ());
  }

  /**
   * Emit one {@code <svrl:property-reference property="id">} per id in the assert/report's
   * {@code properties} attribute. The reference's text content is the resolved property's mixed
   * content - interpolated the same way as assert/report messages.
   */
  private static void _appendPropertyReferences (@NonNull final Element aSvrlParent,
                                                 @NonNull final PSAssertReport aAR,
                                                 @Nullable final ICommonsMap <String, PSProperty> aProperties)
  {
    final ICommonsList <String> aIDs = aAR.getAllProperties ();
    if (aIDs == null || aIDs.isEmpty ())
      return;

    if (aProperties == null)
    {
      LOGGER.warn ("Assert/report references properties " + aIDs + " but the schema has no <sch:properties> container");
      return;
    }

    for (final String sID : aIDs)
    {
      final PSProperty aProp = aProperties.get (sID);
      if (aProp == null)
      {
        LOGGER.warn ("Property id '" + sID + "' referenced by an assert/report is not defined");
        continue;
      }
      final Element aRef = _addSvrlChild (aSvrlParent, "property-reference");
      aRef.setAttribute ("property", sID);
      if (StringHelper.isNotEmpty (aProp.getRole ()))
        aRef.setAttribute ("role", _escapeAttrValue (aProp.getRole ()));
      if (StringHelper.isNotEmpty (aProp.getScheme ()))
        aRef.setAttribute ("scheme", _escapeAttrValue (aProp.getScheme ()));
      // SVRL property-reference wraps its text content in an <svrl:text> child
      final Element aText = _addSvrlChild (aRef, "text");
      _appendPropertyContent (aText, aProp);
    }
  }

  private static void _appendAssertReport (@NonNull final Element aRuleTemplate,
                                           @NonNull final PSAssertReport aAR,
                                           @Nullable final ICommonsMap <String, PSDiagnostic> aDiagnostics,
                                           @Nullable final ICommonsMap <String, PSProperty> aProperties,
                                           @Nullable final String sLocationAvt)
  {
    final String sTest = aAR.getTest ();
    if (StringHelper.isEmpty (sTest))
    {
      LOGGER.warn ("Skipping " + (aAR.isAssert () ? "assert" : "report") + " with empty test expression");
      return;
    }

    // Assert: fail when test is FALSE -> guard "not(test)" emits <svrl:failed-assert>
    // Report: fire when test is TRUE -> guard "test" emits <svrl:successful-report>
    final boolean bIsAssert = aAR.isAssert ();
    final Element aIf = _addXsltChild (aRuleTemplate, "if");
    aIf.setAttribute ("test", bIsAssert ? "not(" + sTest + ")" : sTest);

    final String sSvrlElementName = bIsAssert ? "failed-assert" : "successful-report";
    final Element aOut = _addSvrlChild (aIf, sSvrlElementName);
    aOut.setAttribute ("test", _escapeAttrValue (sTest));
    // Populate the SVRL location attribute (required by the SVRL XSD) with the canonical XPath of
    // the offending context node, evaluated at runtime. XSLT 3.0 / 2.x can express this as an
    // attribute value template (fn:path(.) resp. phsch:path(.)). XSLT 1.0 has neither, so the
    // location is computed by applying the recursive phsch-path mode templates to the context node
    // via an <xsl:attribute>. It must precede the diagnostic/property/text children.
    if (sLocationAvt != null)
      aOut.setAttribute ("location", sLocationAvt);
    else
    {
      final Element aLocAttr = _addXsltChild (aOut, "attribute");
      aLocAttr.setAttribute ("name", "location");
      final Element aApply = _addXsltChild (aLocAttr, "apply-templates");
      aApply.setAttribute ("select", ".");
      aApply.setAttribute ("mode", PATH_MODE);
    }
    if (StringHelper.isNotEmpty (aAR.getID ()))
      aOut.setAttribute ("id", _escapeAttrValue (aAR.getID ()));
    if (StringHelper.isNotEmpty (aAR.getFlag ()))
      aOut.setAttribute ("flag", _escapeAttrValue (aAR.getFlag ()));
    // Per ISO/IEC 19757-3 Annex D, only role belongs on failed-assert / successful-report;
    // see/icon/fpi belong on the inner <svrl:text> (human-text production).
    _appendRoleAttr (aOut, aAR.getLinkable ());

    // Diagnostic-references must come before the text child per the SVRL XSD ordering
    _appendDiagnosticReferences (aOut, aAR, aDiagnostics);
    // Property-references go alongside diagnostic-references (SVRL XSD choice group)
    _appendPropertyReferences (aOut, aAR, aProperties);

    final Element aText = _addSvrlChild (aOut, "text");
    _appendRichAttrs (aText, aAR.getRich ());
    _appendMessageContent (aText, aAR);
  }

  private static void _appendRuleTemplate (@NonNull final Element aStylesheet,
                                           @NonNull final PSRule aRule,
                                           @NonNull final String sMode,
                                           final int nPriority,
                                           @Nullable final ICommonsMap <String, PSDiagnostic> aDiagnostics,
                                           @Nullable final ICommonsMap <String, PSProperty> aProperties,
                                           @Nullable final String sLocationAvt)
  {
    final Element aTemplate = _addXsltChild (aStylesheet, "template");
    aTemplate.setAttribute ("match", aRule.getContext ());
    aTemplate.setAttribute ("priority", Integer.toString (nPriority));
    aTemplate.setAttribute ("mode", sMode);

    // Rule-level <sch:let> become <xsl:variable> at the top of the rule template, evaluated in the
    // context of the rule. Pattern lets are global variables (see generate).
    _appendLetsAsXsltVariables (aTemplate, aRule.getAllLets ());

    // <svrl:fired-rule context="..."/>
    final Element aFired = _addSvrlChild (aTemplate, "fired-rule");
    aFired.setAttribute ("context", _escapeAttrValue (aRule.getContext ()));
    if (StringHelper.isNotEmpty (aRule.getID ()))
      aFired.setAttribute ("id", _escapeAttrValue (aRule.getID ()));
    if (StringHelper.isNotEmpty (aRule.getFlag ()))
      aFired.setAttribute ("flag", _escapeAttrValue (aRule.getFlag ()));
    // Per ISO/IEC 19757-3 Annex D, <svrl:fired-rule> takes only role from the source rule (see /
    // icon / fpi are not allowed on fired-rule).
    _appendRoleAttr (aFired, aRule.getLinkable ());

    // Per assert/report
    for (final PSAssertReport aAR : aRule.getAllAssertReports ())
      _appendAssertReport (aTemplate, aAR, aDiagnostics, aProperties, sLocationAvt);

    // Descend
    final Element aApply = _addXsltChild (aTemplate, "apply-templates");
    aApply.setAttribute ("mode", sMode);
  }

  private static void _appendPatternTemplates (@NonNull final Element aStylesheet,
                                               @NonNull final PSPattern aPattern,
                                               final int nPatternIdx,
                                               @Nullable final ICommonsMap <String, PSDiagnostic> aDiagnostics,
                                               @Nullable final ICommonsMap <String, PSProperty> aProperties,
                                               @Nullable final String sLocationAvt)
  {
    final String sMode = _getModeName (nPatternIdx);
    final ICommonsList <PSRule> aRules = aPattern.getAllRules ();
    int nRuleIdx = 0;
    for (final PSRule aRule : aRules)
    {
      if (aRule.isAbstract ())
      {
        LOGGER.warn ("Skipping abstract rule '" +
                     aRule.getID () +
                     "' - abstract rules are not yet supported in the Saxon-native engine");
        continue;
      }
      if (StringHelper.isEmpty (aRule.getContext ()))
      {
        LOGGER.warn ("Skipping rule with empty context in pattern '" + aPattern.getID () + "'");
        continue;
      }
      _appendRuleTemplate (aStylesheet,
                           aRule,
                           sMode,
                           aRules.size () - nRuleIdx,
                           aDiagnostics,
                           aProperties,
                           sLocationAvt);
      nRuleIdx++;
    }

    // Catch-all for this mode: descend without firing rules
    final Element aCatchAll = _addXsltChild (aStylesheet, "template");
    aCatchAll.setAttribute ("match", "@*|node()");
    aCatchAll.setAttribute ("priority", "-1");
    aCatchAll.setAttribute ("mode", sMode);

    final Element aApply = _addXsltChild (aCatchAll, "apply-templates");
    aApply.setAttribute ("select", "@*|node()");
    aApply.setAttribute ("mode", sMode);
  }

  /**
   * The body of the XSLT&nbsp;2.0 {@code phsch:path} helper function. Written as a pure
   * XPath&nbsp;2.0 expression (no XSLT&nbsp;3.0 constructs, no {@code xs:} sequence types) that
   * builds a canonical XPath locator for the passed node {@code $n} - one element step per
   * {@code ancestor-or-self::*} plus a trailing attribute step if {@code $n} is an attribute.
   * Namespaced elements/attributes use the namespace-uri predicate form so the result is resolvable
   * without in-scope prefixes. This is the XSLT&nbsp;2.0 stand-in for the XPath&nbsp;3.0
   * {@code fn:path()}.
   */
  private static final String PATH_FUNC_SELECT = "concat(" +
                                                 "string-join(" +
                                                 "for $e in $n/ancestor-or-self::* return " +
                                                 "if (namespace-uri($e) = '') " +
                                                 "then concat('/', name($e), '[', 1 + count($e/preceding-sibling::*[name() = name($e)]), ']') " +
                                                 "else concat('/*:', local-name($e), '[namespace-uri()=\"', namespace-uri($e), '\"][', 1 + count($e/preceding-sibling::*[local-name() = local-name($e) and namespace-uri() = namespace-uri($e)]), ']')" +
                                                 ", '')" +
                                                 ", " +
                                                 "if ($n instance of attribute()) " +
                                                 "then concat('/@', if (namespace-uri($n) = '') then name($n) else concat('*:', local-name($n), '[namespace-uri()=\"', namespace-uri($n), '\"]')) " +
                                                 "else ''" +
                                                 ")";

  /**
   * Like {@link #PATH_FUNC_SELECT}, but the positions are determined by the
   * {@link CSchematronLocationFunctions} extension functions instead of counting the preceding
   * siblings again for every node.
   */
  private static final String PATH_FUNC_SELECT_NATIVE = "concat(" +
                                                        "string-join(" +
                                                        "for $e in $n/ancestor-or-self::* return " +
                                                        "if (namespace-uri($e) = '') " +
                                                        "then concat('/', name($e), '[', " +
                                                        PATH_FUNC_PREFIX +
                                                        ":" +
                                                        CSchematronLocationFunctions.LOCAL_NAME_INDEX_BY_NAME +
                                                        "($e), ']') " +
                                                        "else concat('/*:', local-name($e), '[namespace-uri()=\"', namespace-uri($e), '\"][', " +
                                                        PATH_FUNC_PREFIX +
                                                        ":" +
                                                        CSchematronLocationFunctions.LOCAL_NAME_INDEX_BY_NS_NAME +
                                                        "($e), ']')" +
                                                        ", '')" +
                                                        ", " +
                                                        "if ($n instance of attribute()) " +
                                                        "then concat('/@', if (namespace-uri($n) = '') then name($n) else concat('*:', local-name($n), '[namespace-uri()=\"', namespace-uri($n), '\"]')) " +
                                                        "else ''" +
                                                        ")";

  /**
   * @param eVersion
   *        The target XSLT version. May not be <code>null</code>.
   * @return <code>true</code> if the generated stylesheet needs the {@code phsch:path} helper
   *         {@code xsl:function} - i.e. XSLT&nbsp;2.x, where {@code fn:path()} is not available but
   *         {@code xsl:function} is.
   */
  private static boolean _needsPathFunction (@NonNull final EXsltVersion eVersion)
  {
    // fn:path() is XPath 3.0; xsl:function is XSLT 2.0. Only the [2.0, 3.0) range needs the helper.
    return eVersion == EXsltVersion.XSLT_2_0;
  }

  /**
   * @param eVersion
   *        The target XSLT version. May not be <code>null</code>.
   * @return <code>true</code> if the generated stylesheet needs the recursive {@link #PATH_MODE}
   *         templates - i.e. XSLT&nbsp;1.x, where neither {@code fn:path()} nor
   *         {@code xsl:function} is available.
   */
  private static boolean _needsPathMode (@NonNull final EXsltVersion eVersion)
  {
    return eVersion == EXsltVersion.XSLT_1_0;
  }

  /**
   * @param eVersion
   *        The target XSLT version. May not be <code>null</code>.
   * @param bNativeLocation
   *        <code>true</code> to use the {@link CSchematronLocationFunctions} extension functions.
   * @return The attribute value template for the SVRL {@code location} attribute: {@code fn:path()}
   *         (or {@code phsch:fn-path()} if native) for XSLT&nbsp;3.0, the generated
   *         {@code phsch:path} function for XSLT&nbsp;2.x, or <code>null</code> for XSLT&nbsp;1.x
   *         (which cannot express this as an AVT and instead computes the location via the
   *         {@link #PATH_MODE} templates - see {@link #_appendAssertReport}).
   */
  @Nullable
  private static String _getLocationAttrValue (@NonNull final EXsltVersion eVersion, final boolean bNativeLocation)
  {
    if (!eVersion.isLT (EXsltVersion.XSLT_3_0))
      return bNativeLocation ? "{" + PATH_FUNC_PREFIX + ":" + CSchematronLocationFunctions.LOCAL_NAME_FN_PATH + "(.)}"
                             : "{path(.)}";
    if (_needsPathFunction (eVersion))
      return "{" + PATH_FUNC_PREFIX + ":path(.)}";
    return null;
  }

  /**
   * Emit the {@code phsch:path} helper function ({@link #PATH_FUNC_SELECT}) as a top-level
   * declaration on the stylesheet root. Only used for XSLT&nbsp;2.x output, where {@code fn:path()}
   * is not available.
   */
  private static void _appendPathFunctionXslt2 (@NonNull final Element aStylesheet, final boolean bNativeLocation)
  {
    final Element aFunc = _addXsltChild (aStylesheet, "function");
    aFunc.setAttribute ("name", PATH_FUNC_PREFIX + ":path");
    final Element aParam = _addXsltChild (aFunc, "param");
    aParam.setAttribute ("name", "n");
    final Element aSeq = _addXsltChild (aFunc, "sequence");
    aSeq.setAttribute ("select", bNativeLocation ? PATH_FUNC_SELECT_NATIVE : PATH_FUNC_SELECT);
  }

  /**
   * Append an {@code <xsl:text>} child holding the given literal text.
   */
  private static void _addXsltText (@NonNull final Element aParent, @NonNull final String sText)
  {
    final Element aElem = _addXsltChild (aParent, "text");
    aElem.appendChild (aParent.getOwnerDocument ().createTextNode (sText));
  }

  /**
   * Append an {@code <xsl:value-of select="...">} child.
   */
  private static void _addXsltValueOf (@NonNull final Element aParent, @NonNull final String sSelect)
  {
    final Element aElem = _addXsltChild (aParent, "value-of");
    aElem.setAttribute ("select", sSelect);
  }

  /**
   * Emit the recursive {@link #PATH_MODE} templates - one for elements and one for attributes - as
   * top-level declarations on the stylesheet root. These build a canonical XPath locator by walking
   * {@code parent::*} and are the XSLT&nbsp;1.0 stand-in for {@code fn:path()} (which needs XPath
   * 3.0) and for the {@code phsch:path} function (which needs {@code xsl:function} from XSLT 2.0).
   * The generated path uses the {@code *[local-name()=...]} predicate form so it is resolvable
   * without in-scope prefixes and stays within XPath 1.0.
   */
  private static void _appendPathModeTemplatesXslt1 (@NonNull final Element aStylesheet, final boolean bNativeLocation)
  {
    // <xsl:template match="*" mode="phsch-path">
    {
      final Element aTemplate = _addXsltChild (aStylesheet, "template");
      aTemplate.setAttribute ("match", "*");
      aTemplate.setAttribute ("mode", PATH_MODE);

      final Element aApply = _addXsltChild (aTemplate, "apply-templates");
      aApply.setAttribute ("select", "parent::*");
      aApply.setAttribute ("mode", PATH_MODE);
      _addXsltText (aTemplate, "/");

      final Element aChoose = _addXsltChild (aTemplate, "choose");
      final Element aWhen = _addXsltChild (aChoose, "when");
      aWhen.setAttribute ("test", "namespace-uri()=''");
      _addXsltValueOf (aWhen, "name()");
      _addXsltText (aWhen, "[");
      _addXsltValueOf (aWhen,
                       bNativeLocation ? PATH_FUNC_PREFIX +
                                         ":" +
                                         CSchematronLocationFunctions.LOCAL_NAME_INDEX_BY_NAME +
                                         "(.)" : "1+count(preceding-sibling::*[name()=name(current())])");
      _addXsltText (aWhen, "]");

      final Element aOtherwise = _addXsltChild (aChoose, "otherwise");
      _addXsltText (aOtherwise, "*[local-name()='");
      _addXsltValueOf (aOtherwise, "local-name()");
      _addXsltText (aOtherwise, "' and namespace-uri()='");
      _addXsltValueOf (aOtherwise, "namespace-uri()");
      _addXsltText (aOtherwise, "']");
      _addXsltText (aOtherwise, "[");
      _addXsltValueOf (aOtherwise,
                       bNativeLocation ? PATH_FUNC_PREFIX +
                                         ":" +
                                         CSchematronLocationFunctions.LOCAL_NAME_INDEX_BY_NS_NAME +
                                         "(.)"
                                       : "1+count(preceding-sibling::*[local-name()=local-name(current()) and namespace-uri()=namespace-uri(current())])");
      _addXsltText (aOtherwise, "]");
    }

    // <xsl:template match="@*" mode="phsch-path">
    {
      final Element aTemplate = _addXsltChild (aStylesheet, "template");
      aTemplate.setAttribute ("match", "@*");
      aTemplate.setAttribute ("mode", PATH_MODE);

      final Element aApply = _addXsltChild (aTemplate, "apply-templates");
      aApply.setAttribute ("select", "parent::*");
      aApply.setAttribute ("mode", PATH_MODE);
      _addXsltText (aTemplate, "/@");

      final Element aChoose = _addXsltChild (aTemplate, "choose");
      final Element aWhen = _addXsltChild (aChoose, "when");
      aWhen.setAttribute ("test", "namespace-uri()=''");
      _addXsltValueOf (aWhen, "name()");

      final Element aOtherwise = _addXsltChild (aChoose, "otherwise");
      _addXsltText (aOtherwise, "*[local-name()='");
      _addXsltValueOf (aOtherwise, "local-name()");
      _addXsltText (aOtherwise, "' and namespace-uri()='");
      _addXsltValueOf (aOtherwise, "namespace-uri()");
      _addXsltText (aOtherwise, "']");
    }
  }

  /**
   * Generate an XSLT stylesheet from the passed Schematron schema, restricted to the patterns
   * activated by the named phase, targeting the given XSLT language version.
   *
   * @param aSchema
   *        The parsed schema. May not be <code>null</code>.
   * @param sPhase
   *        The phase to evaluate. May be <code>null</code>, empty or {@link CSchematron#PHASE_ALL}
   *        (process all patterns), {@link CSchematron#PHASE_DEFAULT} (use
   *        {@link PSSchema#getDefaultPhase()}), or a specific phase id.
   * @param eVersion
   *        The XSLT language version to declare on the generated stylesheet's {@code version}
   *        attribute. May not be <code>null</code>.
   * @param bNativeLocation
   *        <code>true</code> to compute the SVRL {@code location} attribute with the
   *        {@link CSchematronLocationFunctions} extension functions, which take linear time. Such a
   *        stylesheet only runs on an XSLT processor that has all of them (see
   *        {@link com.helger.schematron.api.xslt.processor.ISchematronXsltProcessor#isAllLocationFunctionsAvailable()}).
   *        Use <code>false</code> for a portable stylesheet.
   * @return An in-memory XSLT stylesheet document. Never <code>null</code>.
   * @throws IllegalArgumentException
   *         If a schema, phase or pattern let of the active patterns has the name of another one:
   *         all of them become global variables
   * @since 11.2.0
   */
  @NonNull
  public static Document generate (@NonNull final PSSchema aSchema,
                                   @Nullable final String sPhase,
                                   @NonNull final EXsltVersion eVersion,
                                   final boolean bNativeLocation)
  {
    final String sResolvedPhase = _resolvePhase (aSchema, sPhase);
    final ICommonsList <PSPattern> aActivePatterns = _resolveActivePatterns (aSchema, sResolvedPhase);
    // Index diagnostics and properties once instead of searching them for every reference
    final ICommonsMap <String, PSDiagnostic> aDiagnostics = _getDiagnosticsByID (aSchema.getDiagnostics ());
    final ICommonsMap <String, PSProperty> aProperties = _getPropertiesByID (aSchema.getProperties ());

    final Document aDoc = XMLFactory.newDocument ();
    aDoc.appendChild (aDoc.createComment (" Created by ph-schematron-pure-xslt " +
                                          CSchematronVersion.BUILD_VERSION +
                                          " "));
    final Element aStylesheet = aDoc.createElementNS (XSLT_NS, XSLT_PREFIX + ":stylesheet");
    aDoc.appendChild (aStylesheet);

    // Declare all in-scope namespace prefixes on the root so Saxon can resolve the prefixes that
    // appear in XPath attribute values (e.g. my:func() inside test="..."). Without this, only the
    // namespaces referenced as element or attribute names would have visible xmlns bindings.
    _declareNamespacesOnStylesheet (aStylesheet, aSchema);

    aStylesheet.setAttribute ("version", eVersion.getID ());

    // <xsl:output method="xml" indent="no"/>
    final Element aOutput = _addXsltChild (aStylesheet, "output");
    aOutput.setAttribute ("method", "xml");
    aOutput.setAttribute ("indent", "no");

    // For XSLT versions that lack fn:path(), emit a helper used to populate the SVRL location
    // attribute: XSLT 2.x gets the phsch:path xsl:function; XSLT 1.x gets the recursive phsch-path
    // mode templates (no xsl:function available).
    // With native location, all versions call the extension functions, whose prefix is not needed
    // in the SVRL output.
    final String sLocationAvt = _getLocationAttrValue (eVersion, bNativeLocation);
    if (_needsPathFunction (eVersion) || bNativeLocation)
      aStylesheet.setAttributeNS (XMLConstants.XMLNS_ATTRIBUTE_NS_URI,
                                  XMLConstants.XMLNS_ATTRIBUTE + ":" + PATH_FUNC_PREFIX,
                                  PATH_FUNC_NS);
    if (bNativeLocation)
      aStylesheet.setAttribute ("exclude-result-prefixes", PATH_FUNC_PREFIX);
    if (_needsPathFunction (eVersion))
      _appendPathFunctionXslt2 (aStylesheet, bNativeLocation);
    else
      if (_needsPathMode (eVersion))
      {
        _appendPathModeTemplatesXslt1 (aStylesheet, bNativeLocation);
      }

    // Pass through ALL schema-level foreign elements. The XSLT-namespace ones (xsl:function,
    // xsl:include, xsl:key, xsl:import, xsl:variable, ...) give Saxon-native schemas the ability
    // to declare helper functions and modules that are then callable from <sch:assert> /
    // <sch:report> expressions - the differentiating feature of this engine vs
    // ph-schematron-pure. Non-XSLT vendor extensions are passed through verbatim: Saxon ignores
    // anything it does not recognize at stylesheet level, so they are harmless if unused and
    // available to whichever extension is installed.
    _appendForeignElements (aStylesheet, aSchema.getAllForeignElements ());

    // Schema-level <sch:let> become global <xsl:variable>s. Visible in all rule templates.
    final ICommonsMap <String, String> aGlobalLetNames = new CommonsHashMap <> ();
    _registerGlobalLetNames (aSchema.getAllLets (), "the schema", aGlobalLetNames);
    _appendLetsAsXsltVariables (aStylesheet, aSchema.getAllLets ());

    // Phase-level <sch:let>: if a specific phase was selected, its lets are additionally global.
    if (sResolvedPhase != null)
    {
      final PSPhase aPhase = aSchema.getPhaseOfID (sResolvedPhase);
      if (aPhase != null)
      {
        _registerGlobalLetNames (aPhase.getAllLets (), "phase '" + sResolvedPhase + "'", aGlobalLetNames);
        _appendLetsAsXsltVariables (aStylesheet, aPhase.getAllLets ());
      }
    }

    // Pattern-level <sch:let> of the active patterns become global <xsl:variable>s as well: ISO/IEC
    // 19757-3 (5.4.7) calculates them with the context of the instance document root, and they
    // must be in scope in the rule contexts (match patterns) of their pattern, where local
    // variables of a template are not visible. As with the ISO skeleton and SchXslt they are then
    // also visible in other patterns, which real-world Schematrons (e.g. XRechnung) rely on.
    int nLetPatternIdx = 0;
    for (final PSPattern aPattern : aActivePatterns)
    {
      nLetPatternIdx++;
      final String sOwner = StringHelper.isNotEmpty (aPattern.getID ()) ? "pattern '" + aPattern.getID () + "'"
                                                                          : "pattern #" + nLetPatternIdx;
      _registerGlobalLetNames (aPattern.getAllLets (), sOwner, aGlobalLetNames);
      _appendLetsAsXsltVariables (aStylesheet, aPattern.getAllLets ());
    }

    // Root template: emit <svrl:schematron-output> and walk patterns
    _appendRootTemplate (aStylesheet, aSchema, aActivePatterns, sResolvedPhase, eVersion);

    // Per pattern: emit rule context templates + catch-all
    int nPatternIdx = 0;
    for (final PSPattern aPattern : aActivePatterns)
    {
      _appendPatternTemplates (aStylesheet, aPattern, nPatternIdx, aDiagnostics, aProperties, sLocationAvt);
      nPatternIdx++;
    }
    return aDoc;
  }

  /**
   * Generate a portable XSLT stylesheet from the passed Schematron schema, restricted to the
   * patterns activated by the named phase, targeting the given XSLT language version.
   *
   * @param aSchema
   *        The parsed schema. May not be <code>null</code>.
   * @param sPhase
   *        The phase to evaluate. May be <code>null</code>, empty or {@link CSchematron#PHASE_ALL}
   *        (process all patterns), {@link CSchematron#PHASE_DEFAULT} (use
   *        {@link PSSchema#getDefaultPhase()}), or a specific phase id.
   * @param eVersion
   *        The XSLT language version to declare on the generated stylesheet's {@code version}
   *        attribute. May not be <code>null</code>.
   * @return An in-memory XSLT stylesheet document. Never <code>null</code>.
   * @see #generate(PSSchema, String, EXsltVersion, boolean)
   * @since 11.2.0
   */
  @NonNull
  public static Document generate (@NonNull final PSSchema aSchema,
                                   @Nullable final String sPhase,
                                   @NonNull final EXsltVersion eVersion)
  {
    return generate (aSchema, sPhase, eVersion, false);
  }

  /**
   * Generate an XSLT stylesheet from the passed Schematron schema, restricted to the patterns
   * activated by the named phase, targeting the given XSLT language version.
   *
   * @param aSchema
   *        The parsed schema. May not be <code>null</code>.
   * @param sPhase
   *        The phase to evaluate. May be <code>null</code>, empty or {@link CSchematron#PHASE_ALL}
   *        (process all patterns), {@link CSchematron#PHASE_DEFAULT} (use
   *        {@link PSSchema#getDefaultPhase()}), or a specific phase id.
   * @param eVersion
   *        The XSLT language version to declare on the generated stylesheet's {@code version}
   *        attribute. May not be <code>null</code>.
   * @param bNativeLocation
   *        <code>true</code> to compute the SVRL {@code location} attribute with the
   *        {@link CSchematronLocationFunctions} extension functions, <code>false</code> for a
   *        portable stylesheet.
   * @return An in-memory XSLT stylesheet document. Never <code>null</code>.
   * @since 11.0.0
   * @deprecated since 11.2.0 - use {@link #generate(PSSchema, String, EXsltVersion, boolean)}
   *             instead.
   */
  @NonNull
  @Deprecated (forRemoval = true, since = "11.2.0")
  @SuppressWarnings ("removal")
  public static Document generate (@NonNull final PSSchema aSchema,
                                   @Nullable final String sPhase,
                                   @NonNull final EPureXsltVersion eVersion,
                                   final boolean bNativeLocation)
  {
    return generate (aSchema, sPhase, eVersion.getXsltVersion (), bNativeLocation);
  }

  /**
   * Generate a portable XSLT stylesheet from the passed Schematron schema, restricted to the
   * patterns activated by the named phase, targeting the given XSLT language version.
   *
   * @param aSchema
   *        The parsed schema. May not be <code>null</code>.
   * @param sPhase
   *        The phase to evaluate. May be <code>null</code>, empty or {@link CSchematron#PHASE_ALL}
   *        (process all patterns), {@link CSchematron#PHASE_DEFAULT} (use
   *        {@link PSSchema#getDefaultPhase()}), or a specific phase id.
   * @param eVersion
   *        The XSLT language version to declare on the generated stylesheet's {@code version}
   *        attribute. May not be <code>null</code>.
   * @return An in-memory XSLT stylesheet document. Never <code>null</code>.
   * @deprecated since 11.2.0 - use {@link #generate(PSSchema, String, EXsltVersion)} instead.
   */
  @NonNull
  @Deprecated (forRemoval = true, since = "11.2.0")
  @SuppressWarnings ("removal")
  public static Document generate (@NonNull final PSSchema aSchema,
                                   @Nullable final String sPhase,
                                   @NonNull final EPureXsltVersion eVersion)
  {
    return generate (aSchema, sPhase, eVersion.getXsltVersion (), false);
  }
}
