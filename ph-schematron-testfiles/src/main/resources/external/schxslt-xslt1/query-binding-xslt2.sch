<?xml version="1.0" encoding="UTF-8"?>
<!--
  Schematron with the XSLT 2.0 query binding - SchXslt 1 (XSLT 1) must reject it.
-->
<schema xmlns="http://purl.oclc.org/dsdl/schematron" queryBinding="xslt2">
  <pattern>
    <rule context="/order">
      <assert test="exists(@id)">The order has no ID.</assert>
    </rule>
  </pattern>
</schema>
