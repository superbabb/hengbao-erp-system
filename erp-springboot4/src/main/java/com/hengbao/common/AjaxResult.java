package com.hengbao.common;

import java.util.LinkedHashMap;

/**
 * 通用接口响应，保存业务状态码、提示消息和可选的响应字段。
 * @author pigzhu
 */
public class AjaxResult extends LinkedHashMap<String, Object> {
    /**
     * 创建包含业务状态码和提示消息的响应。
     * @param code 业务状态码
     * @param message 提示消息
     */
    public AjaxResult(int code, String message) {
        put("code", code);
        put("msg", message);
    }

    /**
     * 创建标准成功响应。
     * @return 业务状态码为 200 的响应
     */
    public static AjaxResult success() {
        return new AjaxResult(200, "操作成功");
    }

    /**
     * 创建成功响应，数据非空时写入 data 字段。
     * @param data 可为空的业务数据
     * @return 成功响应
     */
    public static AjaxResult success(Object data) {
        return data == null ? success() : success().with("data", data);
    }

    /**
     * 创建标准业务失败响应。
     * @param message 失败提示消息
     * @return 业务状态码为 500 的响应
     */
    public static AjaxResult error(String message) {
        return new AjaxResult(500, message);
    }

    /**
     * 设置一个响应字段。
     * @param key 字段名
     * @param value 字段值
     * @return 当前响应，支持链式调用
     */
    public AjaxResult with(String key, Object value) {
        put(key, value);
        return this;
    }
}
