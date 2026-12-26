package io.github.seenings.file.model;

import java.io.InputStream;

/**
 * 语音资源：录音流与文件名称，由控制器按扩展名推断响应 Content-Type。
 *
 * @param inputStream 录音输入流
 * @param fileName    文件名称（含扩展名）
 * @author 池老师
 */
public record VoiceResource(InputStream inputStream, String fileName) {
}
