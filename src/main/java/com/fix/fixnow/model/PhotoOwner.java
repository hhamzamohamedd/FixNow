package com.fix.fixnow.model;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;

@MappedSuperclass
public abstract class PhotoOwner {
    @ElementCollection(fetch = FetchType.LAZY)
    @OrderColumn(name = "photo_index")
    @Column(name = "jpeg_data")
    @Lob
    private List<byte[]> photos = new ArrayList<>();

    // Chat polling and dashboard rendering should not load the image bytes.
    private Integer photoCount;

    public int getPhotoCount() { return photoCount == null ? 0 : photoCount; }

    public void attachPhotos(List<byte[]> images) {
        photos.addAll(images);
        photoCount = photos.size();
    }

    public byte[] photoAt(int index) { return photos.get(index); }
}
