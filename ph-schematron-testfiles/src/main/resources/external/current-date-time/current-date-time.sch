<?xml version="1.0" encoding="UTF-8"?>
<!--
  Depends on the current date and time and on the implicit time zone of the
  validation, like BR-KSA-04 of ZATCA: the issue date (without a time zone) must
  not be in the future. The reports return the implicit time zone and the
  current date and time. Use together with current-date-time.xml.
-->
<schema xmlns="http://purl.oclc.org/dsdl/schematron" queryBinding="xslt2">
  <ns prefix="xs" uri="http://www.w3.org/2001/XMLSchema"/>
  <pattern>
    <rule context="/invoice">
      <assert id="NOT-IN-FUTURE" test="xs:date(issue-date) le current-date()">The issue date must not be in the future</assert>
      <report id="TIMEZONE" test="true()"><value-of select="implicit-timezone()"/></report>
      <report id="NOW" test="true()"><value-of select="current-dateTime()"/></report>
    </rule>
  </pattern>
</schema>
