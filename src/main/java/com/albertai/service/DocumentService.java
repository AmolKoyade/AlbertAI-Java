package com.albertai.service;

import com.albertai.model.UploadInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;

@Service
public class DocumentService {
    public static final long MAX_FILE_SIZE_BYTES = 20L * 1024 * 1024;
    public static final int MAX_DOC_CHARS = 30000;
    private static final Set<String> IMAGE_EXTS = Set.of(".jpg", ".jpeg", ".png", ".webp", ".bmp", ".gif", ".tif", ".tiff");

    public UploadInfo process(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) return null;
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("File too large. Maximum allowed size is 20 MB.");
        }

        UploadInfo info = new UploadInfo();
        info.setName(file.getOriginalFilename() == null ? "file" : file.getOriginalFilename());
        info.setContentType(file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT));
        info.setSize(file.getSize());
        info.setBytes(file.getBytes());

        String name = info.getName().toLowerCase(Locale.ROOT);
        String mime = info.getContentType();
        boolean isImage = (mime.startsWith("image/")) || endsWithAny(name, IMAGE_EXTS);

        if (isImage) {
            info.setImage(true);
            info.setImageBase64(encodeImage(info.getBytes()));
            return info;
        }

        info.setImage(false);
        info.setExtractedText(extractText(info.getBytes(), name, mime));
        return info;
    }

    public boolean isImageNameOrType(String name, String contentType) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String m = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        return m.startsWith("image/") || endsWithAny(n, IMAGE_EXTS);
    }

    private boolean endsWithAny(String name, Set<String> exts) {
        for (String ext : exts) if (name.endsWith(ext)) return true;
        return false;
    }

    private String extractText(byte[] bytes, String name, String mime) throws Exception {
        String text = "";
        if (mime.contains("pdf") || name.endsWith(".pdf")) {
            try (PDDocument doc = Loader.loadPDF(bytes)) {
                PDFTextStripper stripper = new PDFTextStripper();
                text = stripper.getText(doc);
            }
        } else if (mime.contains("wordprocessingml.document") || name.endsWith(".docx")) {
            try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
                StringBuilder sb = new StringBuilder();
                for (XWPFParagraph p : doc.getParagraphs()) {
                    if (p.getText() != null && !p.getText().isBlank()) sb.append(p.getText()).append("\n");
                }
                for (XWPFTable table : doc.getTables()) {
                    for (XWPFTableRow row : table.getRows()) {
                        StringBuilder rowSb = new StringBuilder();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            if (rowSb.length() > 0) rowSb.append(" | ");
                            rowSb.append(cell.getText() == null ? "" : cell.getText().trim());
                        }
                        if (rowSb.length() > 0) sb.append(rowSb).append("\n");
                    }
                }
                text = sb.toString();
            }
        } else if (mime.contains("csv") || name.endsWith(".csv")) {
            text = parseCsv(bytes);
        } else if (mime.contains("xml") || name.endsWith(".xml")) {
            text = parseXml(bytes);
        } else if (mime.contains("json") || name.endsWith(".json")) {
            text = prettyJson(bytes);
        } else if (mime.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".log")) {
            text = decode(bytes);
        } else {
            // best-effort: try as text
            String decoded = decode(bytes);
            text = decoded;
        }

        if (text == null) text = "";
        text = text.trim();
        if (text.length() > MAX_DOC_CHARS) {
            text = text.substring(0, MAX_DOC_CHARS) + "\n\n... (document truncated for length)";
        }
        return text;
    }

    private String parseCsv(byte[] bytes) {
        String raw = decode(bytes);
        String[] lines = raw.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(lines.length, 500);
        for (int i = 0; i < limit; i++) {
            String line = lines[i].trim();
            if (!line.isEmpty()) sb.append(line).append("\n");
        }
        if (lines.length > 500) sb.append("... (truncated: showing first 500 rows)");
        return sb.toString();
    }

    private String parseXml(byte[] bytes) throws Exception {
        // simple extraction of text nodes
        String raw = decode(bytes);
        // remove tags crudely but safely enough for Q&A context
        String text = raw.replaceAll("<\\?xml[^>]*\\?>", " ")
                .replaceAll("<[^>]+>", "\n")
                .replaceAll("&amp;", "&")
                .replaceAll("&lt;", "<")
                .replaceAll("&gt;", ">")
                .replaceAll("&quot;", "\"")
                .replaceAll("&#39;", "'");
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (!t.isEmpty()) sb.append(t).append("\n");
        }
        return sb.toString();
    }

    private String prettyJson(byte[] bytes) {
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            Object obj = mapper.readValue(bytes, Object.class);
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (Exception e) {
            return decode(bytes);
        }
    }

    private String decode(byte[] bytes) {
        try {
            String s = new String(bytes, StandardCharsets.UTF_8);
            // strip BOM
            if (!s.isEmpty() && s.charAt(0) == '\uFEFF') s = s.substring(1);
            return s;
        } catch (Exception e) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    private String encodeImage(byte[] bytes) throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        if (img == null) throw new IllegalArgumentException("Could not read image file.");
        // resize to max 1024
        int w = img.getWidth();
        int h = img.getHeight();
        int max = 1024;
        if (w > max || h > max) {
            double scale = Math.min((double) max / w, (double) max / h);
            int nw = Math.max(1, (int) Math.round(w * scale));
            int nh = Math.max(1, (int) Math.round(h * scale));
            BufferedImage resized = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = resized.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, nw, nh);
            g.drawImage(img, 0, 0, nw, nh, null);
            g.dispose();
            img = resized;
        } else if (img.getType() != BufferedImage.TYPE_INT_RGB) {
            BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.drawImage(img, 0, 0, null);
            g.dispose();
            img = rgb;
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        return Base64.getEncoder().encodeToString(baos.toByteArray());
    }
}
