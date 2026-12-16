package com.hmdp.controller;

import cn.hutool.core.util.StrUtil;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.model.ObjectMetadata;
import com.hmdp.config.OssProperties;
import com.hmdp.result.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@RestController
@RequestMapping("upload")
public class UploadController {

    private static final Set<String> ALLOWED_SUFFIXES = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp");
    private static final String BLOG_KEY_PREFIX = "blogs/";
    /** 仅允许操作本服务生成的 blogs/{d1}/{d2}/{uuid}.{suffix}，防止越权删除其他对象 */
    private static final Pattern BLOG_KEY_PATTERN = Pattern.compile("blogs/[0-9a-f]/[0-9a-f]/[0-9a-f-]{36}\\.[a-z0-9]+");

    @Resource
    private OSS ossClient;

    @Resource
    private OssProperties ossProperties;

    @PostMapping("blog")
    public Result uploadImage(@RequestParam("file") MultipartFile image) {
        if (image.isEmpty()) {
            return Result.fail("文件不能为空");
        }
        String suffix = resolveSuffix(image.getOriginalFilename());
        if (!ALLOWED_SUFFIXES.contains(suffix)) {
            return Result.fail("仅支持上传 jpg/jpeg/png/gif/webp/bmp 格式的图片");
        }
        String key = createNewKey(suffix);
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentType(contentTypeOf(suffix));
        try (InputStream in = image.getInputStream()) {
            ossClient.putObject(ossProperties.getBucket(), key, in, metadata);
        } catch (IOException | OSSException e) {
            log.error("文件上传失败，key={}", key, e);
            return Result.fail("文件上传失败");
        }
        log.debug("文件上传成功，{}", key);
        return Result.ok(ossProperties.urlPrefix() + key);
    }

    @GetMapping("/blog/delete")
    public Result deleteBlogImg(@RequestParam("name") String filename) {
        String key = resolveObjectKey(filename);
        if (key == null) {
            return Result.fail("错误的文件名称");
        }
        try {
            ossClient.deleteObject(ossProperties.getBucket(), key);
        } catch (OSSException e) {
            log.error("文件删除失败，key={}", key, e);
            return Result.fail("文件删除失败");
        }
        return Result.ok();
    }

    private String resolveObjectKey(String filename) {
        if (StrUtil.isBlank(filename)) {
            return null;
        }
        String value = filename.trim();
        if (value.startsWith("http://") || value.startsWith("https://")) {
            int pathStart = value.indexOf('/', value.indexOf("//") + 2);
            if (pathStart < 0) {
                return null;
            }
            int queryStart = value.indexOf('?', pathStart);
            value = queryStart < 0 ? value.substring(pathStart + 1) : value.substring(pathStart + 1, queryStart);
        }
        return BLOG_KEY_PATTERN.matcher(value).matches() ? value : null;
    }

    private String resolveSuffix(String originalFilename) {
        if (StrUtil.isBlank(originalFilename)) {
            return "";
        }
        String suffix = StrUtil.subAfter(originalFilename, ".", true);
        return suffix == null ? "" : suffix.toLowerCase(Locale.ROOT);
    }

    private String contentTypeOf(String suffix) {
        return switch (suffix) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            default -> "application/octet-stream";
        };
    }

    private String createNewKey(String suffix) {
        String name = UUID.randomUUID().toString();
        int hash = name.hashCode();
        String d1 = Integer.toHexString(hash & 0xF);
        String d2 = Integer.toHexString((hash >> 4) & 0xF);
        return StrUtil.format("{}{}/{}/{}.{}", BLOG_KEY_PREFIX, d1, d2, name, suffix);
    }
}
