<?xml version="1.0" encoding="UTF-8"?>
<!--
  Schematron with the XSLT 1.0 query binding for SchXslt 1 (XSLT 1). Uses an
  include, an abstract pattern, an abstract rule, a let, phases and diagnostics
  so that all steps of the SchXslt pipeline (include, expand, compile) are used.
  Use together with order-valid.xml and order-invalid.xml.
-->
<schema xmlns="http://purl.oclc.org/dsdl/schematron"
        queryBinding="xslt"
        defaultPhase="all">
  <title>Orders for XSLT 1</title>
  <let name="maxLines" value="3"/>
  <phase id="all">
    <active pattern="order"/>
    <active pattern="lines"/>
    <active pattern="amounts"/>
  </phase>
  <phase id="lines-only">
    <active pattern="lines"/>
  </phase>
  <pattern id="order">
    <rule context="/order">
      <assert test="@id" diagnostics="d-id">The order has no ID.</assert>
      <assert test="string-length(@currency) = 3">The currency must have 3 characters.</assert>
    </rule>
  </pattern>
  <include href="order-lines.incl"/>
  <pattern abstract="true" id="positive">
    <rule context="$element">
      <assert test="number($value) &gt; 0"><name/> must have a positive <value-of select="name($value)"/>.</assert>
    </rule>
  </pattern>
  <pattern id="amounts" is-a="positive">
    <param name="element" value="line"/>
    <param name="value" value="@amount"/>
  </pattern>
  <diagnostics>
    <diagnostic id="d-id">Add an ID to the order element.</diagnostic>
  </diagnostics>
</schema>
