package com.forcartech.common.core.render;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Chrome headless 截图渲染（设计文档 §3.7 路线 A）。
 *
 * @author zyj
 * @date 2026/9/15
 * @description
 * <p>零新增 Java 依赖：自包含 HTML（内联 X6 JSON + X6 UMD 脚本）→ 本机 Chrome/Edge headless 截图 →
 * JDK ImageIO 压缩（长边 ≤ maxLongSide、PNG → JPEG）。
 * <p>失败一律降级：无 Chrome、超时、渲染空白都只返回 {@link Optional#empty()}，不阻断主链路（§7）。
 * <p><b>已知风险 R-3</b>：后端截图的保真度取决于 HTML 里用的 X6 版本与前端一致，
 * 落地前需做"同一份 JSON 双端截图比对"。
 * <p>本类不做 Spring 装配，由调用方构造 {@link Config} 后使用。
 */
public class ScreenshotRenderer {

    private static final Logger log = LoggerFactory.getLogger(ScreenshotRenderer.class);

    /** 等待 X6 异步渲染完成的关键参数，缺失会截到空白页 */
    private static final String DEFAULT_VIRTUAL_TIME_BUDGET_MS = "3000";

    /**
     * 渲染配置。
     *
     * @param chromePath        Chrome/Edge 可执行文件路径；为空则自动探测
     * @param workDir           临时工作目录（HTML / PNG 落盘位置）
     * @param timeoutSeconds    单次截图超时
     * @param viewportWidth     视口宽
     * @param viewportHeight    视口高
     * @param maxLongSide       输出图长边上限（DeepSeek 单图 token 上限 1024，需压缩）
     * @param jpegQuality       JPEG 质量（0~1），null 则输出 PNG
     * @param x6ScriptUrl       X6 UMD 脚本地址，支持 https CDN 或 file:///
     */
    public record Config(String chromePath, Path workDir, int timeoutSeconds, int viewportWidth,
                         int viewportHeight, int maxLongSide, Float jpegQuality, String x6ScriptUrl) {

        public static Config defaults() {
            return new Config(null, Path.of(System.getProperty("java.io.tmpdir"), "v-circuit-shot"),
                    30, 1920, 1080, 1600, 0.8f,
                    "https://unpkg.com/@antv/x6@2.18.1/dist/x6.js");
        }

        public Config {
            timeoutSeconds = timeoutSeconds <= 0 ? 30 : timeoutSeconds;
            viewportWidth = viewportWidth <= 0 ? 1920 : viewportWidth;
            viewportHeight = viewportHeight <= 0 ? 1080 : viewportHeight;
            maxLongSide = maxLongSide <= 0 ? 1600 : maxLongSide;
        }
    }

    /**
     * 截图结果。
     *
     * @param bytes    图片字节
     * @param mimeType MIME 类型（image/jpeg 或 image/png）
     * @param width    实际宽
     * @param height   实际高
     */
    public record Shot(byte[] bytes, String mimeType, int width, int height) {
    }

    private final Config config;

    public ScreenshotRenderer(Config config) {
        this.config = config == null ? Config.defaults() : config;
    }

    /**
     * 渲染并截图。
     *
     * @param x6Json X6 图 JSON
     * @return 成功返回截图；无浏览器 / 超时 / 渲染失败返回空
     */
    public Optional<Shot> capture(String x6Json) {
        if (x6Json == null || x6Json.isBlank()) {
            return Optional.empty();
        }
        Optional<Path> chrome = resolveChrome();
        if (chrome.isEmpty()) {
            log.warn("未找到 Chrome/Edge 可执行文件，跳过截图（视觉自审降级）");
            return Optional.empty();
        }
        Path html = null;
        Path png = null;
        try {
            Path workspace = Files.createDirectories(config.workDir());
            String stamp = "x6-" + System.nanoTime();
            html = workspace.resolve(stamp + ".html");
            png = workspace.resolve(stamp + ".png");
            Files.writeString(html, buildHtml(x6Json), StandardCharsets.UTF_8);

            if (!runChrome(chrome.get(), html, png)) {
                return Optional.empty();
            }
            if (!Files.exists(png) || Files.size(png) == 0) {
                log.warn("截图文件为空，视为渲染失败");
                return Optional.empty();
            }
            byte[] raw = Files.readAllBytes(png);

            BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(raw));
            if (image == null) {
                log.warn("截图无法解码为图片");
                return Optional.empty();
            }
            BufferedImage scaled = downscale(image);
            byte[] out = config.jpegQuality() == null ? toPng(scaled) : toJpeg(scaled, config.jpegQuality());
            return Optional.of(new Shot(out, config.jpegQuality() == null ? "image/png" : "image/jpeg",
                    scaled.getWidth(), scaled.getHeight()));
        } catch (Exception e) {
            log.warn("截图失败，已降级跳过：{}", e.getMessage());
            return Optional.empty();
        } finally {
            deleteQuietly(html);
            deleteQuietly(png);
        }
    }

    // ------------------------------------------------------------------ Chrome

    /**
     * 定位浏览器：显式配置 → 环境变量 → 常见安装路径。
     */
    public Optional<Path> resolveChrome() {
        if (config.chromePath() != null && !config.chromePath().isBlank()) {
            Path path = Path.of(config.chromePath());
            return Files.isExecutable(path) ? Optional.of(path) : Optional.empty();
        }
        List<String> candidates = new ArrayList<>();
        String env = System.getenv("CHROME_PATH");
        if (env != null && !env.isBlank()) {
            candidates.add(env);
        }
        candidates.add("C:/Program Files/Google/Chrome/Application/chrome.exe");
        candidates.add("C:/Program Files (x86)/Google/Chrome/Application/chrome.exe");
        candidates.add("C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe");
        candidates.add("C:/Program Files/Microsoft/Edge/Application/msedge.exe");
        candidates.add("/usr/bin/google-chrome");
        candidates.add("/usr/bin/chromium");
        candidates.add("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
        for (String candidate : candidates) {
            Path path = Path.of(candidate);
            if (Files.isExecutable(path)) {
                return Optional.of(path);
            }
        }
        return Optional.empty();
    }

    /**
     * 执行 headless 截图。
     */
    private boolean runChrome(Path chrome, Path html, Path png) {
        List<String> command = List.of(
                chrome.toString(),
                "--headless=new",
                "--disable-gpu",
                "--hide-scrollbars",
                "--no-sandbox",
                "--window-size=" + config.viewportWidth() + "," + config.viewportHeight(),
                "--virtual-time-budget=" + DEFAULT_VIRTUAL_TIME_BUDGET_MS,
                "--screenshot=" + png.toAbsolutePath(),
                html.toUri().toString()
        );
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            boolean finished = process.waitFor(config.timeoutSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("Chrome 截图超时（{}s），已终止", config.timeoutSeconds());
                return false;
            }
            return process.exitValue() == 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return false;
        } catch (IOException e) {
            log.warn("启动 Chrome 失败：{}", e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------ HTML

    /**
     * 自包含渲染页：加载 X6 → 注入 JSON → 自适应画布。
     */
    String buildHtml(String x6Json) {
        String data = x6Json.replace("</", "<\\/");
        return """
                <!DOCTYPE html>
                <html lang="zh">
                <head>
                  <meta charset="UTF-8"/>
                  <style>
                    html,body,#container{margin:0;padding:0;width:100%%;height:100%%;background:#ffffff;}
                  </style>
                </head>
                <body>
                  <div id="container"></div>
                  <script src="%s"></script>
                  <script>
                    (function () {
                      var data = %s;
                      var graph = new X6.Graph({
                        container: document.getElementById('container'),
                        grid: false,
                        interacting: false,
                        panning: false,
                        background: { color: '#ffffff' }
                      });
                      graph.fromJSON(data);
                      graph.zoomToFit({ padding: 20, maxScale: 1 });
                      graph.centerContent();
                    })();
                  </script>
                </body>
                </html>
                """.formatted(config.x6ScriptUrl(), data);
    }

    // ------------------------------------------------------------------ 压缩

    /**
     * 长边等比缩放到 {@code maxLongSide} 以内；未超限返回原图。
     */
    private BufferedImage downscale(BufferedImage source) {
        int max = Math.max(source.getWidth(), source.getHeight());
        if (max <= config.maxLongSide()) {
            return source;
        }
        double ratio = (double) config.maxLongSide() / max;
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private byte[] toJpeg(BufferedImage image, float quality) throws IOException {
        BufferedImage rgb = image.getType() == BufferedImage.TYPE_INT_RGB ? image : toRgb(image);
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            return toPng(rgb);
        }
        ImageWriter writer = writers.next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(rgb, null, null), param);
            stream.flush();
            return out.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private byte[] toPng(BufferedImage image) throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        }
    }

    private BufferedImage toRgb(BufferedImage image) {
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return rgb;
    }

    private void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 临时文件清理失败不影响主链路
        }
    }
}
