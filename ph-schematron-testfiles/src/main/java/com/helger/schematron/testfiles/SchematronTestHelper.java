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
package com.helger.schematron.testfiles;

import java.io.File;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.Immutable;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.lang.ClassPathHelper;
import com.helger.base.string.StringHelper;
import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.ICommonsList;
import com.helger.io.file.FileSystemRecursiveIterator;
import com.helger.io.resource.ClassPathResource;
import com.helger.io.resource.IReadableResource;
import com.helger.xml.microdom.IMicroDocument;
import com.helger.xml.microdom.IMicroElement;
import com.helger.xml.microdom.serialize.MicroReader;

/**
 * A utility class to list all the available test files.
 *
 * @author Philip Helger
 */
@Immutable
public final class SchematronTestHelper
{
  private static final Logger LOGGER = LoggerFactory.getLogger (SchematronTestHelper.class);
  private static final String BASE_PATH = "external/";
  private static final String BASE_PATH_SCHXSLT_XSLT1 = "external/schxslt-xslt1/";
  private static final ICommonsList <SchematronTestFile> SCH = _readDirIndex (new ClassPathResource ("external/test-sch/dirindex.xml",
                                                                                                     getCL ()),
                                                                              BASE_PATH);
  private static final ICommonsList <SchematronTestFile> SCH_SCHXSLT_XSLT1 = _readDirIndex (new ClassPathResource ("external/schxslt-xslt1/test-sch/dirindex.xml",
                                                                                                                   getCL ()),
                                                                                            BASE_PATH_SCHXSLT_XSLT1);
  private static final ICommonsList <SchematronTestFile> SVRL = _readDirIndex (new ClassPathResource ("external/test-svrl/dirindex.xml",
                                                                                                      getCL ()),
                                                                               BASE_PATH);
  private static final ICommonsList <SchematronTestFile> XML = _readDirIndex (new ClassPathResource ("external/test-xml/dirindex.xml",
                                                                                                     getCL ()),
                                                                              BASE_PATH);

  public static @NonNull ClassLoader getCL ()
  {
    return SchematronTestHelper.class.getClassLoader ();
  }

  @NonNull
  private static ICommonsList <SchematronTestFile> _readDirIndex (@NonNull final IReadableResource aRes,
                                                                  @NonNull final String sBasePath)
  {
    if (false)
      ClassPathHelper.getAllClassPathEntries ().forEach (x -> {
        LOGGER.info (x);
        if (new File (x).isDirectory ())
        {
          final FileSystemRecursiveIterator it = new FileSystemRecursiveIterator (new File (x));
          it.forEach (y -> LOGGER.info (StringHelper.getRepeated ("  ", it.getLevel ()) + y));
        }
      });
    ValueEnforcer.notNull (aRes, "Resource");
    ValueEnforcer.isTrue (aRes.exists (), () -> "Resource " + aRes + " does not exist!");

    final ICommonsList <SchematronTestFile> ret = new CommonsArrayList <> ();
    final IMicroDocument aDoc = MicroReader.readMicroXML (aRes);
    if (aDoc == null)
      throw new IllegalArgumentException ("Failed to open/parse " + aRes + " as XML");
    String sLastParentDirBaseName = null;
    for (final IMicroElement eItem : aDoc.getDocumentElement ().getAllChildElements ())
      if (eItem.getTagName ().equals ("directory"))
        sLastParentDirBaseName = sBasePath + eItem.getAttributeValue ("basename");
      else
        if (eItem.getTagName ().equals ("file"))
          ret.add (new SchematronTestFile (sLastParentDirBaseName,
                                           new ClassPathResource (sBasePath + eItem.getAttributeValue ("name")),
                                           eItem.getAttributeValue ("basename")));
        else
          throw new IllegalArgumentException ("Cannot handle " + eItem);
    return ret;
  }

  private SchematronTestHelper ()
  {}

  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllValidSchematronFiles ()
  {
    return SCH.getAllMapped (aFile -> !aFile.getFileBaseName ().startsWith ("invalid") &&
                                      !aFile.getParentDirBaseName ().endsWith ("include"),
                             SchematronTestFile::getResource);
  }

  /**
   * @return The copies of the valid Schematron test files that are compatible with XSLT 1.0, with
   *         the query binding <code>xslt</code>, for the SchXslt 1 engine for XSLT 1. Below
   *         <code>external/schxslt-xslt1/test-sch/</code>, with the same relative paths as the
   *         originals.
   */
  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllValidSchematronXslt1Files ()
  {
    return SCH_SCHXSLT_XSLT1.getAllMapped (aFile -> !aFile.getFileBaseName ().startsWith ("invalid") &&
                                                    !aFile.getParentDirBaseName ().endsWith ("include"),
                                           SchematronTestFile::getResource);
  }

  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllInvalidSchematronFiles ()
  {
    return SCH.getAllMapped (aFile -> aFile.getFileBaseName ().startsWith ("invalid") &&
                                      !aFile.getParentDirBaseName ().endsWith ("include"),
                             SchematronTestFile::getResource);
  }

  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllValidSVRLFiles ()
  {
    return SVRL.getAllMapped (aFile -> !aFile.getFileBaseName ().startsWith ("invalid"),
                              SchematronTestFile::getResource);
  }

  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllInvalidSVRLFiles ()
  {
    return SVRL.getAllMapped (aFile -> aFile.getFileBaseName ().startsWith ("invalid"),
                              SchematronTestFile::getResource);
  }

  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllValidXMLFiles ()
  {
    return XML.getAllMapped (aFile -> !aFile.getFileBaseName ().startsWith ("invalid"),
                             SchematronTestFile::getResource);
  }

  @NonNull
  @Nonempty
  public static ICommonsList <IReadableResource> getAllInvalidXMLFiles ()
  {
    return XML.getAllMapped (aFile -> aFile.getFileBaseName ().startsWith ("invalid"), SchematronTestFile::getResource);
  }
}
