package com.forcartech.common.util;

import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.contentstream.operator.color.SetNonStrokingColor;
import org.apache.pdfbox.contentstream.operator.color.SetNonStrokingColorN;
import org.apache.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace;
import org.apache.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor;
import org.apache.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor;
import org.apache.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor;
import org.apache.pdfbox.contentstream.operator.color.SetStrokingColor;
import org.apache.pdfbox.contentstream.operator.color.SetStrokingColorN;
import org.apache.pdfbox.contentstream.operator.color.SetStrokingColorSpace;
import org.apache.pdfbox.contentstream.operator.color.SetStrokingDeviceCMYKColor;
import org.apache.pdfbox.contentstream.operator.color.SetStrokingDeviceGrayColor;
import org.apache.pdfbox.contentstream.operator.color.SetStrokingDeviceRGBColor;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.state.PDGraphicsState;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.io.Serial;
import java.io.Writer;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 从带文字层和矢量器件框的整车电气原理图中提取针脚定义。
 * 文字用于定位节点和对齐针脚，矢量边界用于限定器件框和连接器的搜索范围。
 *
 * @author zyj
 */
public final class CircuitPdfPinExtractor {

    private static final String PIN_TOKEN = "[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*";
    private static final String NUMERIC_PIN_TOKEN = "[0-9]+(?:-[0-9]+)*";
    private static final Pattern PIN_NUMBER = Pattern.compile(PIN_TOKEN);
    private static final Pattern NUMERIC_PIN = Pattern.compile(NUMERIC_PIN_TOKEN);
    private static final Pattern PIN_LAST = Pattern.compile("^(.+?)\\s+(" + PIN_TOKEN + ")$");
    private static final Pattern PREFIXED_PIN_FIRST = Pattern.compile("^[A-Za-z]+(" + NUMERIC_PIN_TOKEN + ")\\s+(.+)$");
    private static final Pattern PREFIXED_PIN_LAST = Pattern.compile("^(.+?)\\s+[A-Za-z]+(" + NUMERIC_PIN_TOKEN + ")$");
    private static final Pattern CONNECTOR_SLOT_PIN = Pattern.compile("[A-Za-z][0-9]+");
    private static final Pattern NUMBERED_DEFINITION = Pattern.compile("^([0-9]+)\\s+(.+)$");
    private static final Pattern PIN_SORT_PART = Pattern.compile("\\d+|\\D+");
    private static final Pattern COMPONENT_NAME_SUFFIX = Pattern.compile("[A-Za-z]+");
    private static final Pattern CONNECTOR_REFERENCE = Pattern.compile(
            "/\\s*" + PIN_TOKEN + "\\s*/\\s*(" + PIN_TOKEN + ")\\s*/\\s*" + PIN_TOKEN + "$");
    private static final double SHARED_EDGE_TOLERANCE = 1;
    private static final int UNKNOWN_TEXT_COLOR = -1;
    private static final String UNRECOGNIZED_PIN = "未识别针脚定义";

    private CircuitPdfPinExtractor() {
    }

    public record PinRow(String nodeCode, String componentName, String pinNumber,
                         String definition, Integer pageNumber, String status) {
    }

    public static final class NoTextLayerException extends IOException {
        @Serial
        private static final long serialVersionUID = 1L;

        private NoTextLayerException() {
            super("PDF 没有可提取的文字层");
        }
    }

    /**
     * 按节点首次出现的顺序分组，每组按针脚号自然升序输出。
     */
    public static List<PinRow> extract(Path pdf, Collection<String> nodeCodes) throws IOException {
        Map<String, NodeMatches> nodes = new LinkedHashMap<>();
        for (String value : nodeCodes) {
            String code = value.strip().toUpperCase(Locale.ROOT);
            if (!code.isEmpty()) {
                nodes.computeIfAbsent(code, ignored -> new NodeMatches());
            }
        }
        if (nodes.isEmpty()) {
            return List.of();
        }
        try (PDDocument document = PDDocument.load(pdf.toFile())) {
            PageScanner scanner = new PageScanner(nodes);
            scanner.writeText(document, Writer.nullWriter());
            if (!scanner.hasText) {
                throw new NoTextLayerException();
            }
        }

        List<PinRow> result = new ArrayList<>();
        nodes.forEach((code, matches) -> result.addAll(matches.rows(code)));
        return List.copyOf(result);
    }

    private static final class NodeMatches {
        private final Set<Integer> pages = new LinkedHashSet<>();
        private final Set<Integer> referencePages = new LinkedHashSet<>();
        private final Map<Integer, String> componentNamesByPage = new LinkedHashMap<>();
        private final Set<PinRow> pins = new LinkedHashSet<>();

        private List<PinRow> rows(String code) {
            if (pages.isEmpty()) {
                if (!referencePages.isEmpty()) {
                    return referencePages.stream()
                            .map(page -> new PinRow(code, "", "", "", page, "仅找到跨页引用"))
                            .toList();
                }
                return List.of(new PinRow(code, "", "", "", null, "未找到节点"));
            }

            Map<Integer, List<PinRow>> pinsByPage = new LinkedHashMap<>();
            Map<String, String> firstDefinitionByPin = new LinkedHashMap<>();
            Set<String> conflictingPins = new LinkedHashSet<>();
            // 冲突按节点内的针脚号判定，跨页定义也参与比较。输出保留各自的来源页。
            for (PinRow row : pins) {
                pinsByPage.computeIfAbsent(row.pageNumber(), ignored -> new ArrayList<>()).add(row);
                if (row.definition().isEmpty()) {
                    continue;
                }
                String firstDefinition = firstDefinitionByPin.putIfAbsent(row.pinNumber(), row.definition());
                if (firstDefinition != null && !firstDefinition.equals(row.definition())) {
                    conflictingPins.add(row.pinNumber());
                }
            }

            List<PinRow> result = new ArrayList<>();
            for (int pageNumber : pages) {
                List<PinRow> pagePins = pinsByPage.get(pageNumber);
                if (pagePins != null) {
                    for (PinRow row : pagePins) {
                        result.add(!row.definition().isEmpty() && conflictingPins.contains(row.pinNumber())
                                ? new PinRow(code, row.componentName(), row.pinNumber(), row.definition(),
                                pageNumber, "定义冲突，待复核")
                                : row);
                    }
                } else if (pins.isEmpty() || componentNamesByPage.containsKey(pageNumber)) {
                    // 已在其他页找到针脚时，仅记录有器件框的未识别页，过滤单独的连接器引用。
                    result.add(new PinRow(code, componentNamesByPage.getOrDefault(pageNumber, ""),
                            "", "", pageNumber, UNRECOGNIZED_PIN));
                }
            }
            result.sort(Comparator.comparing(PinRow::pinNumber, CircuitPdfPinExtractor::comparePinNumbers)
                    .thenComparing(PinRow::pageNumber));
            return result;
        }
    }

    private static int comparePinNumbers(String left, String right) {
        if (left.isEmpty() || right.isEmpty()) {
            return Boolean.compare(left.isEmpty(), right.isEmpty());
        }
        var leftParts = PIN_SORT_PART.matcher(left);
        var rightParts = PIN_SORT_PART.matcher(right);
        // 数字片段按数值比较，保持 A2 在 A10 前、1-2 在 1-10 前。
        while (leftParts.find()) {
            if (!rightParts.find()) {
                return 1;
            }
            String leftPart = leftParts.group();
            String rightPart = rightParts.group();
            boolean leftNumeric = Character.isDigit(leftPart.charAt(0));
            boolean rightNumeric = Character.isDigit(rightPart.charAt(0));
            int comparison;
            if (leftNumeric != rightNumeric) {
                comparison = leftNumeric ? -1 : 1;
            } else if (leftNumeric) {
                comparison = new BigInteger(leftPart).compareTo(new BigInteger(rightPart));
            } else {
                comparison = leftPart.compareToIgnoreCase(rightPart);
            }
            if (comparison != 0) {
                return comparison;
            }
        }
        return rightParts.find() ? -1 : 0;
    }

    private record Glyph(String text, int direction, float x, float y, float endX, float fontSize) {
    }

    private record TextRun(String text, int direction, float x, float y, float endX, float fontSize) {
        double centerX() {
            return (x + endX) / 2.0;
        }
    }

    /** 原行用于读取器件名称和配对回退。分色行用于拆开与针脚定义共用基线的线束标注。 */
    private record PageText(List<TextRun> horizontal, List<TextRun> byColor) {
    }

    private record NumberedDefinition(String number, String meaning) {
    }

    private static final class PageScanner extends PDFTextStripper {
        private final Map<String, NodeMatches> nodes;
        private final Set<Glyph> glyphs = new LinkedHashSet<>();
        private final Map<Integer, Set<Glyph>> glyphsByColor = new LinkedHashMap<>();
        // 同一个绘制颜色对象会用于多个字形，缓存每页的 RGB 转换结果。
        private final Map<PDColor, Integer> rgbByPaint = new IdentityHashMap<>();
        private boolean hasText;

        private PageScanner(Map<String, NodeMatches> nodes) throws IOException {
            this.nodes = nodes;
            // PDFTextStripper 默认不读取颜色操作符，需注册它们以在字形回调中取得颜色。
            addOperator(new SetNonStrokingColor());
            addOperator(new SetNonStrokingColorN());
            addOperator(new SetNonStrokingColorSpace());
            addOperator(new SetNonStrokingDeviceCMYKColor());
            addOperator(new SetNonStrokingDeviceGrayColor());
            addOperator(new SetNonStrokingDeviceRGBColor());
            addOperator(new SetStrokingColor());
            addOperator(new SetStrokingColorN());
            addOperator(new SetStrokingColorSpace());
            addOperator(new SetStrokingDeviceCMYKColor());
            addOperator(new SetStrokingDeviceGrayColor());
            addOperator(new SetStrokingDeviceRGBColor());
        }

        @Override
        protected void processTextPosition(TextPosition position) {
            String text = position.getUnicode();
            if (text != null && !text.isEmpty()) {
                float x = position.getXDirAdj();
                Glyph glyph = new Glyph(text.replace('\u00a0', ' '), (int) position.getDir(), x,
                        position.getYDirAdj(), x + position.getWidthDirAdj(), position.getFontSizeInPt());
                glyphs.add(glyph);
                if (glyph.direction() == 0) {
                    glyphsByColor.computeIfAbsent(textColor(), ignored -> new LinkedHashSet<>()).add(glyph);
                }
            }
        }

        private int textColor() {
            PDGraphicsState state = getGraphicsState();
            var mode = state.getTextState().getRenderingMode();
            if (mode.isFill()) {
                return rgbByPaint.computeIfAbsent(state.getNonStrokingColor(), CircuitPdfPinExtractor::rgb);
            }
            if (mode.isStroke()) {
                return rgbByPaint.computeIfAbsent(state.getStrokingColor(), CircuitPdfPinExtractor::rgb);
            }
            return UNKNOWN_TEXT_COLOR;
        }

        @Override
        protected void endPage(PDPage page) throws IOException {
            List<TextRun> runs = buildRuns(glyphs);
            glyphs.clear();
            rgbByPaint.clear();
            hasText |= !runs.isEmpty();
            int pageNumber = getCurrentPageNo();
            List<TextRun> headings = new ArrayList<>();
            List<TextRun> horizontal = new ArrayList<>();
            List<TextRun> connectorLabels = new ArrayList<>();
            for (TextRun run : runs) {
                NodeMatches matches = nodes.get(run.text().toUpperCase(Locale.ROOT));
                if (matches != null) {
                    matches.pages.add(pageNumber);
                }
                if (run.direction() == 0) {
                    horizontal.add(run);
                    if (matches != null) {
                        headings.add(run);
                    } else if (run.text().indexOf('/') >= 0) {
                        recordConnectorReference(run.text(), pageNumber);
                    }
                } else if (matches != null && (run.direction() == 90 || run.direction() == 270)) {
                    connectorLabels.add(run);
                }
            }
            if (headings.isEmpty() && connectorLabels.isEmpty()) {
                glyphsByColor.clear();
                return;
            }

            List<TextRun> colored = glyphsByColor.size() <= 1 ? horizontal : glyphsByColor.values().stream()
                    .flatMap(sameColor -> buildRuns(sameColor).stream())
                    .toList();
            PageText text = new PageText(horizontal, colored);
            glyphsByColor.clear();

            // 只在文字层命中目标节点的页面上扫描矢量边框。
            FrameScanner scanner = new FrameScanner(page);
            scanner.processPage(page);
            Set<String> resolvedHeadings = new LinkedHashSet<>();
            for (TextRun heading : headings) {
                String code = heading.text().toUpperCase(Locale.ROOT);
                String name = componentName(heading, horizontal);
                NodeMatches matches = nodes.get(code);
                for (Rectangle2D frame : scanner.frames) {
                    if (isFrameHeading(heading, frame)) {
                        matches.componentNamesByPage.putIfAbsent(pageNumber, name);
                        if (extractPins(code, name, pageNumber, frame, null, text, matches.pins)) {
                            resolvedHeadings.add(code);
                        }
                    }
                }
            }

            // 横排标题已配对时跳过同页的竖排编号，避免从同一器件重复提取针脚。
            for (TextRun label : connectorLabels) {
                String code = label.text().toUpperCase(Locale.ROOT);
                if (!resolvedHeadings.contains(code)) {
                    extractConnectorPins(code, label, pageNumber, scanner, text, nodes.get(code));
                }
            }
        }

        private void recordConnectorReference(String text, int pageNumber) {
            // 跨页标注以“/针脚/连接器编号/器件编号”结尾，只记录实际出现的引用页。
            var reference = CONNECTOR_REFERENCE.matcher(text);
            if (reference.find()) {
                NodeMatches matches = nodes.get(reference.group(1).toUpperCase(Locale.ROOT));
                if (matches != null) {
                    matches.referencePages.add(pageNumber);
                }
            }
        }

        private void extractConnectorPins(String code, TextRun label, int pageNumber, FrameScanner scanner,
                                          PageText text, NodeMatches matches) {
            PDRectangle crop = scanner.cropBox;
            // 竖排文字的坐标沿文字方向增长，这里换算为页面左上角坐标。
            double x = label.direction() == 90 ? label.y() : crop.getWidth() - label.y();
            double y = label.direction() == 90 ? crop.getHeight() - label.centerX() : label.centerX();
            for (Rectangle2D connector : scanner.connectors) {
                if (!containsConnectorLabel(connector, label, x, y)) {
                    continue;
                }
                for (Rectangle2D frame : scanner.frames) {
                    if (!isAttachedConnector(connector, frame)) {
                        continue;
                    }
                    String name = text.horizontal().stream()
                            .filter(heading -> isFrameHeading(heading, frame))
                            .max(Comparator.comparingDouble(TextRun::y))
                            .map(heading -> componentName(heading, text.horizontal()))
                            .orElse("");
                    name = suffixedConnectorName(name, connector, frame, label.fontSize(), text.horizontal());
                    matches.componentNamesByPage.putIfAbsent(pageNumber, name);
                    extractPins(code, name, pageNumber, frame, connector, text, matches.pins);
                }
            }
        }
    }

    private static int rgb(PDColor color) {
        if (color == null || color.getColorSpace() == null || color.isPattern()) {
            return UNKNOWN_TEXT_COLOR;
        }
        try {
            return color.toRGB();
        } catch (IOException | UnsupportedOperationException e) {
            return UNKNOWN_TEXT_COLOR;
        }
    }

    private static List<TextRun> buildRuns(Set<Glyph> glyphs) {
        List<Glyph> sorted = glyphs.stream()
                .sorted(Comparator.comparingInt(Glyph::direction)
                        .thenComparingDouble(Glyph::y).thenComparingDouble(Glyph::x))
                .toList();
        List<TextRun> runs = new ArrayList<>();
        for (int start = 0; start < sorted.size(); ) {
            Glyph first = sorted.get(start);
            int end = start + 1;
            // 基线误差在同一行内通常小于一个 PDF 点。
            while (end < sorted.size() && sorted.get(end).direction() == first.direction()
                    && sorted.get(end).y() - first.y() <= 1) {
                end++;
            }
            List<Glyph> line = new ArrayList<>(sorted.subList(start, end));
            line.sort(Comparator.comparingDouble(Glyph::x));
            appendRuns(line, runs);
            start = end;
        }
        return runs;
    }

    private static void appendRuns(List<Glyph> line, List<TextRun> runs) {
        Glyph first = line.getFirst();
        StringBuilder text = new StringBuilder(first.text());
        float endX = first.endX();
        for (Glyph glyph : line.subList(1, line.size())) {
            float gap = glyph.x() - endX;
            // 按字号区分词间距和图元间距，让分开绘制的针脚号与定义仍能拼在一起。
            if (gap > 0.75 * first.fontSize()) {
                addRun(runs, first, endX, text);
                first = glyph;
                text.setLength(0);
                endX = glyph.x();
            } else if (gap > 0.18 * first.fontSize()) {
                text.append(' ');
            }
            text.append(glyph.text());
            endX = Math.max(endX, glyph.endX());
        }
        addRun(runs, first, endX, text);
    }

    private static void addRun(List<TextRun> runs, Glyph first, float endX, StringBuilder text) {
        String value = text.toString().strip().replaceAll("\\s+", " ");
        if (!value.isEmpty()) {
            runs.add(new TextRun(value, first.direction(), first.x(), first.y(), endX, first.fontSize()));
        }
    }

    private static String componentName(TextRun heading, List<TextRun> runs) {
        return runs.stream()
                .filter(run -> run.y() < heading.y() && heading.y() - run.y() <= 2.5 * heading.fontSize())
                .filter(run -> Math.abs(run.centerX() - heading.centerX()) <= 1.5 * heading.fontSize())
                .max(Comparator.comparingDouble(TextRun::y))
                .map(TextRun::text)
                .orElse("");
    }

    private static boolean isFrameHeading(TextRun heading, Rectangle2D frame) {
        double gap = frame.getMinY() - heading.y();
        return gap >= 0 && gap <= 2 * heading.fontSize()
                && Math.abs(frame.getCenterX() - heading.centerX()) <= 1.5 * heading.fontSize();
    }

    private static boolean isAttachedConnector(Rectangle2D connector, Rectangle2D frame) {
        boolean sharesSide = Math.abs(connector.getMaxX() - frame.getMinX()) <= SHARED_EDGE_TOLERANCE
                || Math.abs(connector.getMinX() - frame.getMaxX()) <= SHARED_EDGE_TOLERANCE;
        return sharesSide && connector.getMinY() >= frame.getMinY() - SHARED_EDGE_TOLERANCE
                && connector.getMaxY() <= frame.getMaxY() + SHARED_EDGE_TOLERANCE;
    }

    private static boolean containsConnectorLabel(Rectangle2D connector, TextRun label, double x, double y) {
        // 竖排字的基线可能落在色块边缘外，字形仍与色块相交。
        double glyphWidth = 0.75 * label.fontSize();
        double minX = label.direction() == 90 ? x - glyphWidth : x;
        double maxX = label.direction() == 90 ? x : x + glyphWidth;
        return y >= connector.getMinY() && y <= connector.getMaxY()
                && minX <= connector.getMaxX() && maxX >= connector.getMinX()
                && connector.getWidth() <= 5 * label.fontSize();
    }

    private static String suffixedConnectorName(String baseName, Rectangle2D connector, Rectangle2D frame,
                                                float fontSize, List<TextRun> runs) {
        if (baseName.isEmpty()) {
            return baseName;
        }
        boolean connectorOnLeft = connector.getCenterX() < frame.getCenterX();
        double margin = 1.5 * fontSize;
        // 从连接器旁以器件名称开头的标题读取后缀，保留图纸写法。
        return runs.stream()
                .filter(run -> run.y() <= connector.getMinY() && connector.getMinY() - run.y() <= margin)
                .filter(run -> run.text().startsWith(baseName)
                        && COMPONENT_NAME_SUFFIX.matcher(run.text().substring(baseName.length()).strip()).matches())
                .filter(run -> connectorCaptionGap(run, connector, connectorOnLeft) <= margin)
                .min(Comparator.comparingDouble(run -> connector.getMinY() - run.y()
                        + connectorCaptionGap(run, connector, connectorOnLeft)))
                .map(TextRun::text)
                .orElse(baseName);
    }

    private static double connectorCaptionGap(TextRun run, Rectangle2D connector, boolean connectorOnLeft) {
        // 左侧连接器的标题向左展开，右侧则向右展开。
        double textEdge = connectorOnLeft ? run.endX() : run.x();
        return Math.max(0, Math.max(connector.getMinX() - textEdge, textEdge - connector.getMaxX()));
    }

    private static boolean extractPins(String code, String name, int pageNumber, Rectangle2D frame,
                                       Rectangle2D connector, PageText text, Set<PinRow> pins) {
        List<TextRun> connectorPins = pinLabels(text.byColor(), frame, connector);
        Set<TextRun> pinLabels = new LinkedHashSet<>(connectorPins);
        if (text.byColor() != text.horizontal()) {
            pinLabels.addAll(pinLabels(text.horizontal(), frame, connector));
        }
        boolean found = false;
        for (TextRun label : pinLabels) {
            Set<String> meanings = pinDefinitions(label, frame, connector != null, text.byColor());
            if (meanings.isEmpty() && text.byColor() != text.horizontal()) {
                // 数字和定义本身也可能用不同颜色，分色未匹配时按原行再试。
                meanings = pinDefinitions(label, frame, connector != null, text.horizontal());
            }
            for (String meaning : meanings) {
                // 保留所有通过边框、对齐和编号校验的定义，汇总时会标记互相冲突的记录。
                pins.add(new PinRow(code, name, label.text(), meaning, pageNumber, "已找到"));
                found = true;
            }
        }
        if (connector == null) {
            return found;
        }
        if (!found && extractPinsByNumberedRow(code, name, pageNumber, frame, connectorPins, text.byColor(), pins)) {
            return true;
        }
        // 同一连接器可能混用两种写法，整组同行校验通过后再补齐缺少编号的定义。
        return extractNumericPinsByAlignedRow(code, name, pageNumber, frame, connectorPins, text.byColor(), pins)
                || found;
    }

    private static boolean extractPinsByNumberedRow(String code, String name, int pageNumber, Rectangle2D frame,
                                                    List<TextRun> labels, List<TextRun> runs, Set<PinRow> pins) {
        Map<String, Set<NumberedDefinition>> candidatesByPin = new LinkedHashMap<>();
        Map<String, Set<String>> pinsByInternalNumber = new LinkedHashMap<>();
        for (TextRun label : labels) {
            if (!CONNECTOR_SLOT_PIN.matcher(label.text()).matches()) {
                continue;
            }
            Set<NumberedDefinition> candidates = candidatesByPin.computeIfAbsent(label.text(),
                    ignored -> new LinkedHashSet<>());
            boolean onLeft = label.endX() <= frame.getMinX();
            for (TextRun run : runs) {
                if (!isAlignedDefinition(label, run, frame, onLeft)) {
                    continue;
                }
                var definition = NUMBERED_DEFINITION.matcher(run.text());
                if (definition.matches()) {
                    candidates.add(new NumberedDefinition(definition.group(1), definition.group(2)));
                    pinsByInternalNumber.computeIfAbsent(definition.group(1), ignored -> new LinkedHashSet<>())
                            .add(label.text());
                }
            }
        }
        if (pinsByInternalNumber.isEmpty()) {
            return false;
        }
        candidatesByPin.forEach((pin, candidates) -> {
            if (candidates.size() == 1) {
                NumberedDefinition candidate = candidates.iterator().next();
                // 内部编号同时对齐多个外部针脚时保留未识别状态。
                if (pinsByInternalNumber.get(candidate.number()).size() == 1) {
                    pins.add(new PinRow(code, name, pin, candidate.meaning(), pageNumber, "已找到"));
                    return;
                }
            }
            pins.add(new PinRow(code, name, pin, "", pageNumber, UNRECOGNIZED_PIN));
        });
        return true;
    }

    private static boolean extractNumericPinsByAlignedRow(String code, String name, int pageNumber, Rectangle2D frame,
                                                          List<TextRun> labels, List<TextRun> runs, Set<PinRow> pins) {
        if (labels.size() < 2 || labels.stream().anyMatch(label -> !NUMERIC_PIN.matcher(label.text()).matches())) {
            return false;
        }
        Map<String, String> definitionsByPin = new LinkedHashMap<>();
        Set<TextRun> usedDefinitions = new LinkedHashSet<>();
        for (TextRun label : labels) {
            boolean onLeft = label.endX() <= frame.getMinX();
            List<TextRun> candidates = runs.stream()
                    .filter(run -> isAlignedDefinition(label, run, frame, onLeft))
                    .distinct()
                    .toList();
            if (candidates.size() != 1) {
                return false;
            }
            TextRun definition = candidates.getFirst();
            String meaning = pinDefinition(label.text(), definition.text(), onLeft);
            if (meaning == null) {
                meaning = prefixedPinDefinition(label.text(), definition.text(), onLeft);
            }
            if (meaning == null && isUnnumberedDefinition(definition.text())) {
                meaning = definition.text();
            }
            if (meaning == null || !usedDefinitions.add(definition)
                    || definitionsByPin.putIfAbsent(label.text(), meaning) != null) {
                return false;
            }
        }
        definitionsByPin.forEach((pin, definition) ->
                pins.add(new PinRow(code, name, pin, definition, pageNumber, "已找到")));
        return true;
    }

    private static boolean isUnnumberedDefinition(String text) {
        if (text.equals("+") || text.equals("-") || text.equals("−")) {
            return true;
        }
        if (text.codePoints().noneMatch(Character::isLetter)) {
            return false;
        }
        var beginning = PIN_NUMBER.matcher(text);
        if (beginning.lookingAt() && beginning.group().chars().anyMatch(Character::isDigit)
                && (beginning.end() == text.length() || isDefinitionSeparator(text.charAt(beginning.end())))) {
            return false;
        }
        var ending = PIN_LAST.matcher(text);
        return !ending.matches() || ending.group(2).chars().noneMatch(Character::isDigit);
    }

    private static List<TextRun> pinLabels(List<TextRun> runs, Rectangle2D frame, Rectangle2D connector) {
        // 有连接器边界时按色块限定针脚号范围，避免混入同一器件上相邻连接器的针脚。
        return runs.stream()
                .filter(run -> run.y() >= frame.getMinY() && run.y() <= frame.getMaxY())
                .filter(run -> PIN_NUMBER.matcher(run.text()).matches())
                .filter(run -> connector == null
                        ? outsideDistance(run, frame) >= 0 && outsideDistance(run, frame) <= 3 * run.fontSize()
                        : connector.contains(run.x(), run.y()) && run.endX() <= connector.getMaxX())
                .toList();
    }

    private static Set<String> pinDefinitions(TextRun label, Rectangle2D frame, boolean prefixedPinAllowed,
                                              List<TextRun> runs) {
        Set<String> meanings = new LinkedHashSet<>();
        boolean onLeft = label.endX() <= frame.getMinX();
        for (TextRun definition : runs) {
            if (!isAlignedDefinition(label, definition, frame, onLeft)) {
                continue;
            }
            String meaning = pinDefinition(label.text(), definition.text(), onLeft);
            if (meaning == null && prefixedPinAllowed) {
                meaning = prefixedPinDefinition(label.text(), definition.text(), onLeft);
            }
            if (meaning != null) {
                meanings.add(meaning);
            }
        }
        return meanings;
    }

    private static boolean isAlignedDefinition(TextRun label, TextRun definition, Rectangle2D frame, boolean onLeft) {
        if (!frame.contains(definition.x(), definition.y()) || definition.endX() > frame.getMaxX() + 1) {
            return false;
        }
        double inset = onLeft ? definition.x() - frame.getMinX() : frame.getMaxX() - definition.endX();
        // 基线差和内缩距离均随字号放宽，匹配范围仍靠近连接器所在一侧。
        return Math.abs(label.y() - definition.y()) <= 0.4 * label.fontSize() && inset <= 3 * definition.fontSize();
    }

    private static double outsideDistance(TextRun run, Rectangle2D frame) {
        return Math.max(frame.getMinX() - run.endX(), run.x() - frame.getMaxX());
    }

    private static String pinDefinition(String pin, String text, boolean onLeft) {
        if (!onLeft) {
            var ending = PIN_LAST.matcher(text);
            if (ending.matches() && pin.equals(ending.group(2))) {
                return ending.group(1);
            }
        }
        // 先读出完整编号，再检查定义分隔符，避免把 1-1 拆成针脚 1 和定义 -1。
        var beginning = PIN_NUMBER.matcher(text);
        if (beginning.lookingAt() && pin.equals(beginning.group()) && beginning.end() < text.length()
                && isDefinitionSeparator(text.charAt(beginning.end()))) {
            return text.substring(beginning.end()).strip();
        }
        return null;
    }

    private static boolean isDefinitionSeparator(char value) {
        return Character.isWhitespace(value) || value == '+' || value == '-' || value == '−';
    }

    private static String prefixedPinDefinition(String pin, String text, boolean onLeft) {
        // 器件内的 A4 / B4 等带组号，连接器外侧标的是对应的数字针脚号。
        if (!onLeft) {
            var ending = PREFIXED_PIN_LAST.matcher(text);
            if (ending.matches() && pin.equals(ending.group(2))) {
                return ending.group(1);
            }
        }
        // 右侧连接器的框内文字也可能以带组号的针脚开头，如 A65 CAN1_H。
        var beginning = PREFIXED_PIN_FIRST.matcher(text);
        return beginning.matches() && pin.equals(beginning.group(1)) ? beginning.group(2) : null;
    }

    private static final class FrameScanner extends PDFGraphicsStreamEngine {
        private final PDRectangle cropBox;
        private final Path2D.Float path = new Path2D.Float();
        private final Set<Rectangle2D> frames = new LinkedHashSet<>();
        private final Set<Rectangle2D> connectors = new LinkedHashSet<>();

        private FrameScanner(PDPage page) {
            super(page);
            cropBox = page.getCropBox();
        }

        @Override
        public void appendRectangle(Point2D first, Point2D second, Point2D third, Point2D fourth) {
            moveTo((float) first.getX(), (float) first.getY());
            lineTo((float) second.getX(), (float) second.getY());
            lineTo((float) third.getX(), (float) third.getY());
            lineTo((float) fourth.getX(), (float) fourth.getY());
            closePath();
        }

        @Override
        public void moveTo(float x, float y) {
            path.moveTo(x, y);
        }

        @Override
        public void lineTo(float x, float y) {
            path.lineTo(x, y);
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            path.curveTo(x1, y1, x2, y2, x3, y3);
        }

        @Override
        public Point2D getCurrentPoint() {
            return path.getCurrentPoint();
        }

        @Override
        public void closePath() {
            if (path.getCurrentPoint() != null) {
                path.closePath();
            }
        }

        @Override
        public void endPath() {
            path.reset();
        }

        @Override
        public void strokePath() {
            Rectangle2D bounds = path.getBounds2D();
            if (bounds.getWidth() >= 20 && bounds.getHeight() >= 8
                    && (isRectangularOutline(bounds) || hasLongFrameEdges(bounds))) {
                frames.add(pageBounds(bounds));
            }
            endPath();
        }

        private Rectangle2D pageBounds(Rectangle2D bounds) {
            // 绘图路径以左下角为基准，转为文字匹配使用的裁剪区左上角坐标。
            return new Rectangle2D.Double(bounds.getMinX() - cropBox.getLowerLeftX(),
                    cropBox.getUpperRightY() - bounds.getMaxY(), bounds.getWidth(), bounds.getHeight());
        }

        private void collectConnectorBounds() {
            // 一次填充可能包含多块色块，按各自的子路径取边界，避免合并相邻连接器。
            Rectangle2D.Double bounds = new Rectangle2D.Double();
            double[] coordinates = new double[6];
            for (PathIterator iterator = path.getPathIterator(null); !iterator.isDone(); iterator.next()) {
                int segment = iterator.currentSegment(coordinates);
                if (segment == PathIterator.SEG_MOVETO) {
                    addConnectorBounds(bounds);
                    bounds.setRect(coordinates[0], coordinates[1], 0, 0);
                    continue;
                }
                int coordinateCount = switch (segment) {
                    case PathIterator.SEG_LINETO -> 2;
                    case PathIterator.SEG_QUADTO -> 4;
                    case PathIterator.SEG_CUBICTO -> 6;
                    default -> 0;
                };
                for (int index = 0; index < coordinateCount; index += 2) {
                    bounds.add(coordinates[index], coordinates[index + 1]);
                }
            }
            addConnectorBounds(bounds);
        }

        private void addConnectorBounds(Rectangle2D bounds) {
            if (bounds.getWidth() >= 4 && bounds.getHeight() > bounds.getWidth()) {
                connectors.add(pageBounds(bounds));
            }
        }

        private boolean isRectangularOutline(Rectangle2D bounds) {
            double[] coordinates = new double[6];
            int segments = 0;
            for (PathIterator iterator = path.getPathIterator(null); !iterator.isDone(); iterator.next()) {
                int segment = iterator.currentSegment(coordinates);
                if (segment == PathIterator.SEG_CLOSE) {
                    continue;
                }
                if (segment != PathIterator.SEG_MOVETO && segment != PathIterator.SEG_LINETO) {
                    return false;
                }
                double x = coordinates[0];
                double y = coordinates[1];
                if (Math.min(x - bounds.getMinX(), bounds.getMaxX() - x) > 0.1
                        && Math.min(y - bounds.getMinY(), bounds.getMaxY() - y) > 0.1) {
                    return false;
                }
                if (segment == PathIterator.SEG_LINETO) {
                    segments++;
                }
            }
            return segments >= 3;
        }

        private boolean hasLongFrameEdges(Rectangle2D bounds) {
            // 功放等器件框的底边可能有折线标记，顶部和两侧仍保留框线。
            double leftHeight = 0;
            double rightHeight = 0;
            double topWidth = 0;
            double startX = 0;
            double startY = 0;
            double lastX = 0;
            double lastY = 0;
            double[] coordinates = new double[6];
            for (PathIterator iterator = path.getPathIterator(null); !iterator.isDone(); iterator.next()) {
                int segment = iterator.currentSegment(coordinates);
                if (segment != PathIterator.SEG_MOVETO && segment != PathIterator.SEG_LINETO
                        && segment != PathIterator.SEG_CLOSE) {
                    return false;
                }
                // 闭合指令画出的线段也计入边框，某些图纸用它绘制整条侧边。
                double x = segment == PathIterator.SEG_CLOSE ? startX : coordinates[0];
                double y = segment == PathIterator.SEG_CLOSE ? startY : coordinates[1];
                if (segment == PathIterator.SEG_MOVETO) {
                    startX = x;
                    startY = y;
                } else {
                    if (sameEdge(lastX, x, bounds.getMinX())) {
                        leftHeight += Math.abs(y - lastY);
                    } else if (sameEdge(lastX, x, bounds.getMaxX())) {
                        rightHeight += Math.abs(y - lastY);
                    } else if (sameEdge(lastY, y, bounds.getMaxY())) {
                        topWidth += Math.abs(x - lastX);
                    }
                }
                lastX = x;
                lastY = y;
            }
            return leftHeight >= 0.9 * bounds.getHeight() && rightHeight >= 0.9 * bounds.getHeight()
                    && topWidth >= 0.9 * bounds.getWidth();
        }

        private boolean sameEdge(double start, double end, double boundary) {
            return Math.abs(start - boundary) <= 0.1 && Math.abs(end - boundary) <= 0.1;
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
            collectConnectorBounds();
            strokePath();
        }

        @Override
        public void fillPath(int windingRule) {
            collectConnectorBounds();
            endPath();
        }

        @Override
        public void clip(int windingRule) {
        }

        @Override
        public void drawImage(PDImage image) {
        }

        @Override
        public void shadingFill(COSName shadingName) {
        }
    }
}
