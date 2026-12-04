package com.rmcs.service;

import java.io.InputStream;
import java.util.List;

/** 内置工艺模板清单与资源访问。 */
public final class ProcessTemplateCatalog {

    public static final String ONE_POINT = "一个点模板";
    public static final String TWO_POINT = "两个点模板";
    public static final String THREE_POINT = "三个点模板";

    private static final List<String> NAMES = List.of(ONE_POINT, TWO_POINT, THREE_POINT);

    private ProcessTemplateCatalog() {
    }

    public static List<String> names() {
        return NAMES;
    }

    public static boolean contains(String name) {
        return name != null && NAMES.contains(name);
    }

    /** 打开内置模板文件流；调用方负责关闭。 */
    public static InputStream open(String name) {
        if (!contains(name)) return null;
        return ProcessTemplateCatalog.class.getResourceAsStream("/templates/" + name + ".xlsx");
    }
}
