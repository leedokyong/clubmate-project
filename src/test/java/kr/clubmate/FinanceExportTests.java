package kr.clubmate;

import kr.clubmate.service.*;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import static org.junit.jupiter.api.Assertions.*;

class FinanceExportTests {
    @Test void createsValidWorkbookAndUserTextNeverBecomesFormula() throws Exception {
        Map<String,Object> summary=Map.of("expected",new BigDecimal("10000"),"confirmed",10000,"unpaid",0,"refund_due",0,"refunded",0);
        Map<String,Object> row=Map.of("event_title","<화요일 & 운동>","user_name","=HYPERLINK(\"https://example.test\")","status","CONFIRMED","payment_status","CONFIRMED","amount",10000);
        byte[] bytes=new FinanceExport().workbook(Map.of("month","2026-11","basis","event","summary",summary,"rows",List.of(row)));
        Map<String,String> entries=new HashMap<>();
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8)){ZipEntry e;while((e=zip.getNextEntry())!=null)entries.put(e.getName(),new String(zip.readAllBytes(),StandardCharsets.UTF_8));}
        assertTrue(entries.containsKey("[Content_Types].xml"));assertTrue(entries.containsKey("xl/workbook.xml"));assertTrue(entries.containsKey("xl/_rels/workbook.xml.rels"));
        var factory=DocumentBuilderFactory.newInstance();factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        for(var xml:entries.values())assertDoesNotThrow(()->factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        String sheet=entries.get("xl/worksheets/sheet1.xml");assertTrue(sheet.contains("&lt;화요일 &amp; 운동&gt;"));assertTrue(sheet.contains("=HYPERLINK"));assertFalse(sheet.contains("<f>"));
        assertTrue(sheet.contains("<v>10000</v>"));assertTrue(sheet.contains("inlineStr"));
    }
}
