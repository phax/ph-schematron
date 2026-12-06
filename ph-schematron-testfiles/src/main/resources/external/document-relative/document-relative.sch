<?xml version="1.0" encoding="UTF-8"?>
<!--
  Reads a code list relative to the Schematron with document(), like the
  Factur-X / ZUGFeRD Schematrons (#208). The code list codes.xml lies next to
  this file. Use together with document-relative.xml: the code "A" is valid,
  the code "X" is not.
-->
<schema xmlns="http://purl.oclc.org/dsdl/schematron" queryBinding="xslt2">
  <pattern>
    <rule context="/doc/code">
      <assert id="CODE-KNOWN" test=". = document('codes.xml')/codes/code">The code must be in the code list</assert>
    </rule>
  </pattern>
</schema>
