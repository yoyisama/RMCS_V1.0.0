package com.rmcs.service;

import com.rmcs.model.ExportTemplate;
import com.rmcs.model.InspectionRecord;
import com.rmcs.model.ProcessExportFields;
import com.rmcs.model.ProcessStage;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 按模板导出检测履历：同一物资编码/流水号/周期号重复导出时，
 * 延续已有文件的绿色数据区；首次导出则基于内置模板新建文件。
 */
public final class TemplateExportService {

    private static final int DATA_START_ROW = 2;
    private static final int DATA_END_ROW = 24;

    private TemplateExportService() {
    }

    /** 手工输入校验；返回 null 表示通过。 */
    public static String validateFields(ProcessExportFields fields) {
        if (fields == null) return "请填写导出信息";
        if (isBlank(fields.getMaterialCode())) return "请填写物资编码";
        if (fields.getMaterialCode().trim().length() != 6) return "物资编码必须为 6 位字符";
        if (isBlank(fields.getSerialNo())) return "请填写流水号";
        if (fields.getSerialNo().trim().length() != 3) return "流水号必须为 3 位字符";
        if (isBlank(fields.getCycleNo())) return "请填写周期号";
        if (fields.getCycleNo().trim().length() != 4) return "周期号必须为 4 位字符";
        return null;
    }

    /**
     * 在导出目录中查找同一批次已导出的文件。先按约定文件名查找，
     * 再按文件表头中的物资编码/流水号/周期号匹配。
     */
    public static File findExisting(File dir, ProcessExportFields fields) throws IOException {
        if (dir == null || !dir.isDirectory()) return null;
        File named = new File(dir, fileName(fields));
        if (named.isFile() && matchesHeaders(named, fields)) return named;
        File[] files = dir.listFiles((d, name) -> name.toLowerCase().endsWith(".xlsx"));
        if (files == null) return null;
        List<File> candidates = new ArrayList<>();
        for (File f : files) {
            if (f.isFile() && matchesHeaders(f, fields)) candidates.add(f);
        }
        if (candidates.isEmpty()) return null;
        candidates.sort(Comparator.comparingLong(File::lastModified).reversed());
        return candidates.get(0);
    }

    /** 新建文件时的默认文件名。 */
    public static String fileName(ProcessExportFields fields) {
        return safePart(fields.getMaterialCode()) + "_" + safePart(fields.getSerialNo())
                + "_" + safePart(fields.getCycleNo()) + ".xlsx";
    }

    /**
     * 按模板写出。错孔与叠孔模板按记录的左/右分流；同一批次再次导出同一工艺时，
     * 覆盖该工艺绿色列中的原有数据，而不是追加。
     */
    public static ExportResult export(ExportTemplate template, ProcessStage stage,
                                      List<InspectionRecord> records, ProcessExportFields fields,
                                      File target) throws IOException {
        String error = validateFields(fields);
        if (error != null) throw new IllegalArgumentException(error);
        if (template == null) throw new IllegalArgumentException("请选择模板");
        if (stage == null) throw new IllegalArgumentException("请选择工艺");

        boolean exists = target != null && target.isFile() && target.length() > 0;
        Workbook wb;
        if (exists) {
            wb = openExisting(target);
            if (!matchesHeaders(wb, fields)) {
                close(wb);
                throw new IllegalArgumentException("目标文件中的物资编码/流水号/周期号与当前输入不一致，请选择其它文件");
            }
        } else {
            wb = openTemplate(template);
        }

        try {
            Sheet sheet = wb.getSheetAt(0);
            if (!exists) {
                int[] headerCols = template.headerColumns();
                setText(sheet, 0, headerCols[0], fields.getMaterialCode().trim());
                setText(sheet, 0, headerCols[1], fields.getSerialNo().trim());
                setText(sheet, 0, headerCols[2], fields.getCycleNo().trim());
                // pnl 号不在软件中录入，保留模板空白供 Excel 中手工填写。
            }

            List<List<Double>> grouped = splitValues(records, template);
            int[] groupCounts = new int[template.groupCount()];
            int written = 0;
            for (int g = 0; g < template.groupCount(); g++) {
                groupCounts[g] = writeGroup(sheet, template.column(g, stage), grouped.get(g));
                written += groupCounts[g];
            }
            int total = 0;
            for (List<Double> values : grouped) total += values.size();
            int capacity = (DATA_END_ROW - DATA_START_ROW + 1) * template.groupCount();

            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("无法创建导出目录: " + parent.getAbsolutePath());
            }
            try (OutputStream os = new FileOutputStream(target)) {
                wb.write(os);
            }
            return new ExportResult(written, capacity, total - written, exists, groupCounts);
        } finally {
            close(wb);
        }
    }

    /** 判断文件表头是否属于同一批次。 */
    private static boolean matchesHeaders(File file, ProcessExportFields fields) {
        Workbook wb = null;
        try {
            wb = openExisting(file);
            return matchesHeaders(wb, fields);
        } catch (IOException e) {
            return false;
        } finally {
            close(wb);
        }
    }

    private static boolean matchesHeaders(Workbook wb, ProcessExportFields fields) {
        if (wb == null || wb.getNumberOfSheets() == 0) return false;
        Row row = wb.getSheetAt(0).getRow(0);
        if (row == null) return false;
        int[] cols = ExportTemplate.ALIGNMENT.headerColumns();
        String[] expected = {fields.getMaterialCode(), fields.getSerialNo(), fields.getCycleNo()};
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i < cols.length; i++) {
            Cell cell = row.getCell(cols[i]);
            String actual = formatter.formatCellValue(cell).trim();
            if (!expected[i].trim().equals(actual)) return false;
        }
        return true;
    }

    /**
     * 按左/右拆分测量值：错孔叠孔模板中，左侧进「错孔」组，右侧进「叠孔」组；
     * 单组模板所有记录进「错孔」组。
     */
    private static List<List<Double>> splitValues(List<InspectionRecord> records, ExportTemplate template) {
        List<List<Double>> grouped = new ArrayList<>();
        for (int g = 0; g < template.groupCount(); g++) grouped.add(new ArrayList<>());
        if (records == null) return grouped;
        List<InspectionRecord> ordered = new ArrayList<>(records);
        // 履历列表按采集时间正序展示（最早在最上），Excel 保持同样顺序。
        ordered.sort(Comparator.comparing(InspectionRecord::getTime,
                Comparator.nullsLast(Comparator.naturalOrder())));
        for (InspectionRecord rec : ordered) {
            if (rec == null) continue;
            int group = 0;
            if (template.groupCount() > 1 && "右".equals(rec.getLr())) group = 1;
            grouped.get(group).add(Math.round(rec.getMeasuredValue() * 1000.0) / 1000.0);
        }
        return grouped;
    }

    /** 清空并覆写指定绿色列，保留单元格样式。 */
    private static int writeGroup(Sheet sheet, int col, List<Double> values) {
        for (int r = DATA_START_ROW; r <= DATA_END_ROW; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            Cell cell = row.getCell(col);
            if (cell != null) cell.setBlank();
        }
        int written = 0;
        for (int r = DATA_START_ROW; r <= DATA_END_ROW && written < values.size(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) row = sheet.createRow(r);
            Cell cell = row.getCell(col, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
            cell.setCellValue(values.get(written++));
        }
        return written;
    }

    private static Workbook openTemplate(ExportTemplate template) throws IOException {
        String path = "/templates/" + template.getResource() + ".xlsx";
        InputStream in = TemplateExportService.class.getResourceAsStream(path);
        if (in == null) throw new IOException("模板资源不存在：" + path);
        try (InputStream input = in) {
            return new XSSFWorkbook(input);
        }
    }

    private static Workbook openExisting(File file) throws IOException {
        // 用流读取，避免写回同一路径时旧文件句柄仍被 POI 占用。
        try (InputStream in = new FileInputStream(file)) {
            return WorkbookFactory.create(in);
        }
    }

    private static void setText(Sheet sheet, int rowIndex, int colIndex, String value) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) row = sheet.createRow(rowIndex);
        Cell cell = row.getCell(colIndex, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
        cell.setCellValue(value == null ? "" : value);
    }

    private static void close(Workbook wb) {
        if (wb == null) return;
        try {
            wb.close();
        } catch (IOException ignored) {
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String safePart(String value) {
        return isBlank(value) ? "空" : value.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    /** 导出结果。 */
    public static final class ExportResult {
        private final int written;
        private final int capacity;
        private final int skipped;
        private final boolean appended;
        private final int[] groupCounts;

        private ExportResult(int written, int capacity, int skipped, boolean appended, int[] groupCounts) {
            this.written = written;
            this.capacity = capacity;
            this.skipped = skipped;
            this.appended = appended;
            this.groupCounts = groupCounts;
        }

        public int getWritten() { return written; }

        public int getCapacity() { return capacity; }

        public int getSkipped() { return skipped; }

        public boolean isAppended() { return appended; }

        /** 各分组写入条数：0=错孔，1=叠孔。 */
        public int getGroupWritten(int index) {
            return index >= 0 && index < groupCounts.length ? groupCounts[index] : 0;
        }
    }
}
