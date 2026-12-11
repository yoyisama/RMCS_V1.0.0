package com.rmcs.device;

import com.fazecast.jSerialComm.SerialPort;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HIOKI 电阻计串口实现（基于 jSerialComm）。
 * 指令为 ":FETCh?\r\n"（读取最近一次测量值），仪器返回科学计数法字符串，例如 "+1.2345E+03"（单位 Ω）。
 */
public class HiokiResistanceMeter implements ResistanceMeter {

    /** 从返回串中提取数值，兼容 +1.2345E+03 / 1234.5 等格式 */
    private static final Pattern NUMBER_PATTERN =
            Pattern.compile("[-+]?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?");

    /** 单次读取的最大字节数，防止异常数据导致内存膨胀 */
    private static final int MAX_LINE_LENGTH = 256;

    /** 读取设置命令应答的短超时（毫秒） */
    private static final int RESPONSE_TIMEOUT_MS = 300;

    /** 量程设置指令：ASCII "RES:RANG 1\r\n"（52 45 53 3A 52 41 4E 47 20 31 0D 0A） */
    private static final byte[] RANGE_COMMAND = "RES:RANG 1\r\n".getBytes(StandardCharsets.US_ASCII);

    private final SerialConfig config;

    private SerialPort port;
    private OutputStream out;
    private InputStream in;

    public HiokiResistanceMeter(SerialConfig config) {
        this.config = config;
    }

    @Override
    public void open() throws Exception {
        SerialPort target = SerialPort.getCommPort(config.getPortName());
        target.setBaudRate(config.getBaudRate());
        target.setNumDataBits(config.getDataBits());
        target.setNumStopBits(config.getStopBits());
        target.setParity(SerialPort.NO_PARITY);
        target.setComPortTimeouts(SerialPort.TIMEOUT_READ_BLOCKING, config.getReadTimeoutMs(), 0);

        if (!target.openPort()) {
            throw new IOException("无法打开串口 " + config.getPortName()
                    + "，请确认端口未被其它软件占用且线缆已连接");
        }
        this.port = target;
        this.out = target.getOutputStream();
        this.in = target.getInputStream();
    }

    @Override
    public byte[] setRange() throws IOException {
        return writeCommand(RANGE_COMMAND);
    }

    private byte[] writeCommand(byte[] command) throws IOException {
        SerialPort current = this.port;
        if (current == null || !current.isOpen()) {
            throw new IOException("串口未打开，无法下发设置命令");
        }
        out.write(command);
        out.flush();
        return readCommandResponse();
    }

    /**
     * 非阻塞轮询读取设置命令应答：只在缓冲区确有数据时 read，
     * 不依赖 jSerialComm 的读超时异常，避免影响连接状态。
     */
    private byte[] readCommandResponse() throws IOException {
        SerialPort current = this.port;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        long deadline = System.currentTimeMillis() + RESPONSE_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            if (current.bytesAvailable() > 0) {
                int b = in.read();
                if (b >= 0) {
                    buffer.write(b);
                    if (b == '\n' || buffer.size() >= MAX_LINE_LENGTH) break;
                    continue;
                }
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return buffer.toByteArray();
    }

    @Override
    public Measurement measure() throws IOException {
        SerialPort current = this.port;
        if (current == null || !current.isOpen()) {
            throw new IOException("串口未打开，无法执行测量");
        }
        out.write(config.getCommand().getBytes(StandardCharsets.US_ASCII));
        out.flush();

        String line = readResponseLine();
        if (line == null) {
            throw new IOException("读取超时：未接收到电阻计响应，请检查波特率或线缆");
        }
        String raw = line.trim();
        Matcher matcher = NUMBER_PATTERN.matcher(raw);
        if (matcher.find()) {
            try {
                return new Measurement(raw, Double.parseDouble(matcher.group()), true);
            } catch (NumberFormatException ignored) {
                // 解析失败时按无效数据处理，交由下方返回
            }
        }
        return new Measurement(raw, Double.NaN, false);
    }

    /**
     * 按行读取返回数据：遇 '\n' 结束、忽略 '\r'，读到超时或流结束则返回已有内容。
     * 采用字节级读取而非 Scanner，避免其内部缓冲导致读到半包数据。
     */
    private String readResponseLine() throws IOException {
        byte[] bytes = readResponseBytes();
        if (bytes.length == 0) return null;
        return new String(bytes, StandardCharsets.US_ASCII).replace("\r", "").replace("\n", "");
    }

    /** 原始字节读一行，保留 CRLF 便于日志按 HEX 核对。 */
    private byte[] readResponseBytes() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        while (true) {
            int b = in.read();
            if (b == -1) {
                // 阻塞读超时或流已结束
                break;
            }
            buffer.write(b);
            if (b == '\n' || buffer.size() >= MAX_LINE_LENGTH) break;
        }
        return buffer.toByteArray();
    }

    @Override
    public boolean isOpen() {
        return port != null && port.isOpen();
    }

    @Override
    public void close() {
        SerialPort current = this.port;
        this.port = null;
        this.out = null;
        this.in = null;
        if (current != null && current.isOpen()) {
            current.closePort();
        }
    }
}
