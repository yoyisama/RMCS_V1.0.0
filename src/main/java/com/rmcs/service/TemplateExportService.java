package com.rmcs.service;

import com.rmcs.model.ExportTemplate;
import com.rmcs.model.InspectionRecord;
import com.rmcs.model.ProcessExportFields;
import com.rmcs.model.ProcessStage;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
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

    /** 按模板写出或续写；返回写入数量与模板容量。 */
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

            int group = chooseGroup(sheet, template, stage, exists);
            List<Double> values = orderedValues(records);
            int capacity = (DATA_END_ROW - DATA_START_ROW + 1) * template.groupCount();
            int written = writeValues(sheet, template, stage, group, values);

            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("无法创建导出目录: " + parent.getAbsolutePath());
            }
            try (OutputStream os = new FileOutputStream(target)) {
                wb.write(os);
            }
            return new ExportResult(written, capacity, values.size() - written, exists, group);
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

    /** 多分组模板：优先写入绿色空格较多的分组；新文件从「错孔」开始。 */
    private static int chooseGroup(Sheet sheet, ExportTemplate template, ProcessStage stage, boolean exists) {
        if (template.groupCount() == 1) return 0;
        if (!exists) return 0;
        int best = 0;
        int bestFilled = Integer.MAX_VALUE;
        for (int g = 0; g < template.groupCount(); g++) {
            int filled = countFilled(sheet, template.column(g, stage));
            if (filled < bestFilled) {
                bestFilled = filled;
                best = g;
            }
        }
        return best;
    }

    /** 写入选定分组的绿色列，写满后自动续写到另一分组。 */
    private static int writeValues(Sheet sheet, ExportTemplate template, ProcessStage stage,
                                   int group, List<Double> values) {
        int written = 0;
        int order[] = new int[template.groupCount()];
        order[0] = group;
        int next = 0;
        for (int g = 0; g < template.groupCount(); g++) {
            if (g != group) order[++next] = g;
        }
        for (int g : order) {
            int col = template.column(g, stage);
            for (int r = DATA_START_ROW; r <= DATA_END_ROW && written < values.size(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) row = sheet.createRow(r);
                Cell cell = row.getCell(col, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                if (!isCellBlank(cell)) continue;
                cell.setCellValue(values.get(written++));
            }
        }
        return written;
    }

    private static int countFilled(Sheet sheet, int col) {
        int count = 0;
        for (int r = DATA_START_ROW; r <= DATA_END_ROW; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            if (!isCellBlank(row.getCell(col))) count++;
        }
        return count;
    }

    private static boolean isCellBlank(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return true;
        return new DataFormatter().formatCellValue(cell).trim().isEmpty();
    }

    private static List<Double> orderedValues(List<InspectionRecord> records) {
        List<Double> values = new ArrayList<>();
        if (records == null) return values;
        List<InspectionRecord> ordered = new ArrayList<>(records);
        ordered.sort(Comparator.comparing(InspectionRecord::getTime,
                Comparator.nullsLast(Comparator.naturalOrder())));
        for (InspectionRecord rec : ordered) {
            if (rec != null) values.add(Math.round(rec.getMeasuredValue() * 1000.0) / 1000.0);
        }
        return values;
    }

    private static Workbook openTemplate(ExportTemplate template) throws IOException {
        InputStream in = ProcessTemplateCatalog.open(template.getResource());
        if (in == null) throw new IOException("模板资源不存在：" + template.getResource());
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
        private final int group;

        private ExportResult(int written, int capacity, int skipped, boolean appended, int group) {
            this.written = written;
            this.capacity = capacity;
            this.skipped = skipped;
            this.appended = appended;
            this.group = group;
        }

        public int getWritten() { return written; }

        public int getCapacity() { return capacity; }

        public int getSkipped() { return skipped; }

        public boolean isAppended() { return appended; }

        public int getGroup() { return group; }
    }
}
