<?xml version="1.0" encoding="UTF-8"?>
<!--
  Copy of document-relative.sch with the query binding "xslt" (#208).
-->
<schema xmlns="http://purl.oclc.org/dsdl/schematron" queryBinding="xslt">
  <pattern>
    <rule context="/doc/code">
      <assert id="CODE-KNOWN" test=". = document('codes.xml')/codes/code">The code must be in the code list</assert>
    </rule>
  </pattern>
</schema>
