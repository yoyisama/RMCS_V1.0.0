package com.rmcs.controller;

import com.rmcs.model.LogEntry;
import com.rmcs.repository.LogRepository;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 日志查询模态：按日期区间 / 类型 / 关键字从数据库检索系统运行日志，
 * 统计各类数量并支持导出 Excel（.xlsx）。
 */
public class LogQueryController {

    @FXML private ComboBox<String> cbType;
    @FXML private TextField tfKeyword;
    @FXML private DatePicker dpStart;
    @FXML private DatePicker dpEnd;
    @FXML private TableView<LogEntry> table;
    @FXML private TableColumn<LogEntry, String> colTime;
    @FXML private TableColumn<LogEntry, String> colType;
    @FXML private TableColumn<LogEntry, String> colMessage;
    @FXML private Label lblTotal;
    @FXML private Label lblInfo;
    @FXML private Label lblWarn;
    @FXML private Label lblErrorCount;

    private final ObservableList<LogEntry> source = FXCollections.observableArrayList();
    private Runnable onCleared;

    @FXML
    public void initialize() {
        cbType.getItems().addAll("全部", "信息 INFO", "系统 SYSTEM", "PLC", "串口 COM", "成功 SUCCESS", "警告 WARNING", "错误 ERROR");
        cbType.getSelectionModel().selectFirst();
        // 默认查询最近 7 天（满足"日志至少保留一周"的查询需求）
        dpEnd.setValue(LocalDate.now());
        dpStart.setValue(LocalDate.now().minusDays(7));

        colTime.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getFormattedTime()));
        colType.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getType().name()));
        colMessage.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getMessage()));
        colTime.setPrefWidth(150);
        colTime.setMaxWidth(170);
        colType.setPrefWidth(96);
        colType.setMaxWidth(110);
        colType.setCellFactory(c -> new TextFieldTableCell<LogEntry, String>() {
            @Override
            public void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setStyle(""); return; }
                setText(item);
                setStyle(colorOf(item));
            }
        });
        colMessage.setCellFactory(col -> new TableCell<LogEntry, String>() {
            private final javafx.scene.control.Label lbl = new javafx.scene.control.Label();
            {
                lbl.setWrapText(true);
                lbl.setMaxWidth(Double.MAX_VALUE);
                lbl.getStyleClass().add("log-msg-wrap");
                setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
                setPrefWidth(0);
                prefWidthProperty().bind(col.widthProperty().subtract(16));
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setGraphic(null); return; }
                lbl.setText(item);
                setGraphic(lbl);
            }
        });
        table.setRowFactory(tv -> new TableRow<LogEntry>() {
            private final Tooltip tip = new Tooltip();
            {
                setTooltip(tip);
                tip.setWrapText(true);
                tip.setMaxWidth(560);
            }
            @Override
            protected void updateItem(LogEntry item, boolean empty) {
                super.updateItem(item, empty);
                tip.setText(empty || item == null ? null : item.getMessage());
            }
        });

        table.setItems(source);
        table.setPlaceholder(new Label("暂无日志记录"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        refreshStats();
    }

    public void setOnCleared(Runnable onCleared) { this.onCleared = onCleared; }

    /** 打开窗口时从数据库按当前条件加载日志。 */
    public void load() {
        LogEntry.LogType type = null;
        String mode = cbType.getValue() == null ? "全部" : cbType.getValue();
        if (!"全部".equals(mode)) {
            String name = mode.substring(mode.indexOf(' ') + 1);
            try {
                type = LogEntry.LogType.valueOf(name);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String kw = tfKeyword.getText() == null ? "" : tfKeyword.getText().trim();
        LocalDateTime start = dpStart.getValue() == null ? null : dpStart.getValue().atStartOfDay();
        LocalDateTime end = dpEnd.getValue() == null ? null : dpEnd.getValue().atTime(23, 59, 59);
        source.setAll(LogRepository.query(type, kw, start, end));
        refreshStats();
    }

    @FXML
    public void applyFilter() {
        load();
    }

    @FXML
    public void resetFilter() {
        cbType.getSelectionModel().selectFirst();
        tfKeyword.clear();
        dpEnd.setValue(LocalDate.now());
        dpStart.setValue(LocalDate.now().minusDays(7));
        load();
    }

    @FXML
    public void clearAll() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "确定要清空全部系统日志吗？此操作不可恢复。", ButtonType.YES, ButtonType.NO);
        confirm.setTitle("清空日志");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        LogRepository.clearAll();
        source.clear();
        if (onCleared != null) onCleared.run();
        refreshStats();
    }

    @FXML
    public void exportExcel() {
        if (source.isEmpty()) {
            new Alert(Alert.AlertType.WARNING, "没有可导出的数据", ButtonType.OK).showAndWait();
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("导出系统日志 Excel");
        fc.setInitialFileName("系统日志_" + LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".xlsx");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel 文件", "*.xlsx"));
        File file = fc.showSaveDialog(stage());
        if (file == null) return;
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("系统日志");
            org.apache.poi.ss.usermodel.Row header = sheet.createRow(0);
            String[] cols = {"时间", "类型", "内容"};
            for (int i = 0; i < cols.length; i++) header.createCell(i).setCellValue(cols[i]);
            int r = 1;
            for (LogEntry e : source) {
                org.apache.poi.ss.usermodel.Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(e.getFormattedTime());
                row.createCell(1).setCellValue(e.getType().name());
                row.createCell(2).setCellValue(e.getMessage());
            }
            for (int i = 0; i < cols.length; i++) sheet.autoSizeColumn(i);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                wb.write(fos);
            }
            new Alert(Alert.AlertType.INFORMATION,
                    "已导出 " + (r - 1) + " 条日志 → " + file.getName(), ButtonType.OK).showAndWait();
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "导出失败: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    @FXML
    public void close() {
        Stage s = stage();
        if (s != null) s.close();
    }

    private void refreshStats() {
        lblTotal.setText("查询结果: " + source.size() + " 条");
        lblInfo.setText("信息 " + count("INFO") + " · 系统 " + count("SYSTEM") + " · 成功 " + count("SUCCESS"));
        lblWarn.setText("警告 " + count("WARNING"));
        lblErrorCount.setText("错误 " + count("ERROR"));
    }

    private long count(String type) {
        return source.stream().filter(e -> e.getType().name().equals(type)).count();
    }

    private static String colorOf(String type) {
        switch (type) {
            case "INFO":    return "-fx-text-fill: #38bdf8;";
            case "SYSTEM":  return "-fx-text-fill: #94a3b8;";
            case "PLC":     return "-fx-text-fill: #a855f7;";
            case "COM":     return "-fx-text-fill: #22d3ee;";
            case "SUCCESS": return "-fx-text-fill: #22c55e;";
            case "WARNING": return "-fx-text-fill: #fbbf24;";
            case "ERROR":   return "-fx-text-fill: #ef4444;";
            default:        return "";
        }
    }

    private Stage stage() {
        if (table == null || table.getScene() == null) return null;
        return (Stage) table.getScene().getWindow();
    }
}
