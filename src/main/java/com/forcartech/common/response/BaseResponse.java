package com.forcartech.common.response;

import com.forcartech.common.exception.ErrorCode;
import lombok.Data;

import java.io.Serializable;

/**
 * @author zyj
 * @date 2026/29 14:47
 * @description 统一结果封装类
 */
@Data
public class BaseResponse<T> implements Serializable {

    private int code;
    private T data;
    private String message;

    public BaseResponse(int code, T data, String message) {
        this.code = code;
        this.data = data;
        this.message = message;
    }

    public BaseResponse(int code, T data) {
        this(code, data, "");
    }

    public BaseResponse(ErrorCode errorCode) {
        this(errorCode.getCode(), null, errorCode.getMessage());
    }
}
