<?xml version="1.0" encoding="UTF-8"?>
<!--
  Schematron without a query binding - the default query binding is "xslt".
  Use together with order-valid.xml and order-invalid.xml.
-->
<schema xmlns="http://purl.oclc.org/dsdl/schematron">
  <pattern>
    <rule context="/order">
      <assert test="@id">The order has no ID.</assert>
    </rule>
  </pattern>
</schema>
