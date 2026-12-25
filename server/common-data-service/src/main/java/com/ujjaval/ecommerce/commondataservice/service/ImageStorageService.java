package com.ujjaval.ecommerce.commondataservice.service;

import com.ujjaval.ecommerce.commondataservice.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.UUID;

/**
 * Stores uploaded images on disk (a Docker volume in production) and serves them under /images/.
 * The file type is decided from the file's own bytes, never from its name or the browser's content type.
 */
@Service
public class ImageStorageService {

    private enum Kind {
        JPEG("jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
        PNG("png", new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}),
        GIF("gif", new byte[]{'G', 'I', 'F', '8'}),
        WEBP("webp", null);

        final String extension;
        final byte[] magic;

        Kind(String extension, byte[] magic) {
            this.extension = extension;
            this.magic = magic;
        }
    }

    private final Path directory;
    private final long maxBytes;

    public ImageStorageService(@Value("${catalog.uploads.dir:./uploads}") String directory,
                               @Value("${catalog.uploads.max-bytes:5242880}") long maxBytes) throws IOException {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
        Files.createDirectories(this.directory);
    }

    public Path directory() {
        return directory;
    }

    /** Saves the image and returns its public path, e.g. /images/3f2a....jpg */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose an image to upload.");
        }
        if (file.getSize() > maxBytes) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE,
                    "Images must be " + (maxBytes / (1024 * 1024)) + " MB or smaller.");
        }
        byte[] header = new byte[12];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(header, 0, header.length);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The file could not be read.");
        }
        Kind kind = detect(Arrays.copyOf(header, read));
        if (kind == null) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Only JPEG, PNG, WebP and GIF images are accepted.");
        }
        String name = UUID.randomUUID() + "." + kind.extension;
        Path target = directory.resolve(name);
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "The image could not be saved.");
        }
        return "/images/" + name;
    }

    private static Kind detect(byte[] h) {
        if (h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') {
            return Kind.WEBP;
        }
        for (Kind kind : Kind.values()) {
            if (kind.magic != null && h.length >= kind.magic.length
                    && Arrays.equals(Arrays.copyOf(h, kind.magic.length), kind.magic)) {
                return kind;
            }
        }
        return null;
    }
}
