package com.albertai.model;

import java.io.Serializable;

public class UploadInfo implements Serializable {
    private String name;
    private String contentType;
    private long size;
    private byte[] bytes;
    private String extractedText; // for documents
    private String imageBase64;   // for images
    private boolean image;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public long getSize() { return size; }
    public void setSize(long size) { this.size = size; }
    public byte[] getBytes() { return bytes; }
    public void setBytes(byte[] bytes) { this.bytes = bytes; }
    public String getExtractedText() { return extractedText; }
    public void setExtractedText(String extractedText) { this.extractedText = extractedText; }
    public String getImageBase64() { return imageBase64; }
    public void setImageBase64(String imageBase64) { this.imageBase64 = imageBase64; }
    public boolean isImage() { return image; }
    public void setImage(boolean image) { this.image = image; }
}
