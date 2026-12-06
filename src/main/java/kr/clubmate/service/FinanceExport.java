package kr.clubmate.service;

import org.springframework.stereotype.Component;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Minimal Office Open XML workbook; all user input is inline text, never formulas. */
@Component
public class FinanceExport {
    private static final Map<String,String> PAYMENTS=Map.of("UNPAID","미입금","REQUESTED","이체 확인 요청","CONFIRMED","입금 확인","RECHECK","재확인 필요","REFUND_DUE","환불 대기","REFUNDED","환불 완료");
    private static final Map<String,String> REGISTRATIONS=Map.of("CONFIRMED","참석 확정","WAITLIST","대기","CANCELLED","취소");
    @SuppressWarnings("unchecked")
    public byte[] workbook(Map<String,Object> finance) {
        List<List<Object>> rows=new ArrayList<>();
        rows.add(List.of("CLUBMATE 월별 입금 현황",Objects.toString(finance.get("month"),"")));
        rows.add(List.of("조회 기준","event".equals(finance.get("basis"))?"운동 개최월":"입금 확인월"));
        rows.add(List.of("집계 안내",Objects.toString(finance.get("basis_note"),"")));
        Map<String,Object> summary=(Map<String,Object>)finance.get("summary");
        rows.add(List.of("청구 예정액","입금 확인액","미확인 금액","환불 대기액","환불 완료액"));
        rows.add(List.of(summary.get("expected"),summary.get("confirmed"),summary.get("unpaid"),summary.get("refund_due"),summary.get("refunded")));
        rows.add(List.of());
        rows.add(List.of("운동","운동 시작","회원","참석 상태","입금 상태","청구액(원)","입금자명","신고 금액(원)","입금 기한","입금 확인 시각","환불 완료 시각","조회기간 입금액(원)","조회기간 환불액(원)","출석"));
        for(var row:(List<Map<String,Object>>)finance.get("rows")) rows.add(Arrays.asList(row.get("event_title"),row.get("starts_at"),row.getOrDefault("user_name",row.get("name")),REGISTRATIONS.getOrDefault(row.get("status"),""),PAYMENTS.getOrDefault(row.get("payment_status"),""),row.get("amount"),row.get("payer_name"),row.get("reported_amount"),row.get("due_at"),row.get("paid_at"),row.get("refunded_at"),row.get("period_received"),row.get("period_refunded"),row.get("attendance")));
        try(ByteArrayOutputStream out=new ByteArrayOutputStream();ZipOutputStream zip=new ZipOutputStream(out,StandardCharsets.UTF_8)) {
            entry(zip,"[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>");
            entry(zip,"_rels/.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            entry(zip,"xl/workbook.xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"월별 입금 현황\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            entry(zip,"xl/_rels/workbook.xml.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            entry(zip,"xl/styles.xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"맑은 고딕\"/></font><font><b/><sz val=\"11\"/><name val=\"맑은 고딕\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/><xf numFmtId=\"3\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>");
            StringBuilder sheet=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"7\" topLeftCell=\"A8\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><cols><col min=\"1\" max=\"1\" width=\"28\" customWidth=\"1\"/><col min=\"2\" max=\"2\" width=\"23\" customWidth=\"1\"/><col min=\"3\" max=\"8\" width=\"18\" customWidth=\"1\"/><col min=\"9\" max=\"11\" width=\"23\" customWidth=\"1\"/><col min=\"12\" max=\"14\" width=\"20\" customWidth=\"1\"/></cols><sheetData>");
            for(int i=0;i<rows.size();i++){int rowNo=i+1;sheet.append("<row r=\"").append(rowNo).append("\">");List<Object> row=rows.get(i);for(int j=0;j<row.size();j++){Object value=row.get(j);String ref=column(j)+rowNo;if(value instanceof Number){String numeric=new BigDecimal(value.toString()).toPlainString();sheet.append("<c r=\"").append(ref).append("\" s=\"2\"><v>").append(numeric).append("</v></c>");}else{sheet.append("<c r=\"").append(ref).append("\" t=\"inlineStr\" s=\"").append(i==0||i==3||i==6?1:0).append("\"><is><t xml:space=\"preserve\">").append(xml(Objects.toString(value,""))).append("</t></is></c>");}}sheet.append("</row>");}
            sheet.append("</sheetData><autoFilter ref=\"A7:N").append(Math.max(7,rows.size())).append("\"/></worksheet>");entry(zip,"xl/worksheets/sheet1.xml",sheet.toString());zip.finish();return out.toByteArray();
        } catch(IOException e) { throw new IllegalStateException("엑셀 파일 생성에 실패했습니다.",e); }
    }
    private static void entry(ZipOutputStream zip,String name,String value)throws IOException {zip.putNextEntry(new ZipEntry(name));zip.write(value.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
    private static String column(int index) {StringBuilder b=new StringBuilder();for(int i=index+1;i>0;i=(i-1)/26)b.insert(0,(char)('A'+(i-1)%26));return b.toString();}
    private static String xml(String value) {StringBuilder b=new StringBuilder();value.codePoints().filter(c->c==9||c==10||c==13||(c>=32&&c<=0xD7FF)||(c>=0xE000&&c<=0xFFFD)||(c>=0x10000&&c<=0x10FFFF)).forEach(b::appendCodePoint);return b.toString().replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
}
