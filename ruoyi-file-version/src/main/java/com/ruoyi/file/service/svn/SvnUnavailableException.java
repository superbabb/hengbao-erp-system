package com.ruoyi.file.service.svn;

import java.io.IOException;

/**
 * SVN 服务器从本机不可达。
 * <p>
 * 与「地址不存在」区分：这是部署环境的网络隔离问题，换台能访问的机器就正常，
 * 调用方据此提示用户改用浏览器直连，而不是当成用户的地址写错。
 */
public class SvnUnavailableException extends IOException
{
    private static final long serialVersionUID = 1L;

    public SvnUnavailableException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
