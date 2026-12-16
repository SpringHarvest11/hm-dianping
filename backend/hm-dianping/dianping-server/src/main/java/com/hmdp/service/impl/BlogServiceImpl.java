package com.hmdp.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Blog;
import com.hmdp.entity.User;
import com.hmdp.exception.BizException;
import com.hmdp.mapper.BlogMapper;
import com.hmdp.service.IBlogService;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.SystemConstants;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
@Service
public class BlogServiceImpl extends ServiceImpl<BlogMapper, Blog> implements IBlogService {

    private static final int LIKES_PREVIEW_SIZE = 5;

    @Resource
    private IUserService userService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Long saveBlog(Blog blog, Long userId) {
        blog.setUserId(userId);
        save(blog);
        return blog.getId();
    }

    @Override
    public void likeBlog(Long id, Long userId) {
        Blog blog = getById(id);
        if (blog == null) {
            throw new BizException("博客不存在");
        }
        String key = RedisConstants.BLOG_LIKED_KEY + id;
        String member = userId.toString();
        Boolean added = stringRedisTemplate.opsForZSet().add(key, member, System.currentTimeMillis());
        if (Boolean.TRUE.equals(added)) {
            update().setSql("liked = liked + 1").eq("id", id).update();
        } else {
            stringRedisTemplate.opsForZSet().remove(key, member);
            update().setSql("liked = liked - 1").eq("id", id).gt("liked", 0).update();
        }
    }

    @Override
    public Blog queryBlogById(Long id, Long userId) {
        Blog blog = getById(id);
        if (blog == null) {
            throw new BizException("博客不存在");
        }
        User user = userService.getById(blog.getUserId());
        if (user != null) {
            blog.setName(user.getNickName());
            blog.setIcon(user.getIcon());
        }
        blog.setIsLike(isLiked(id, userId));
        return blog;
    }

    @Override
    public List<UserDTO> queryBlogLikes(Long id) {
        String key = RedisConstants.BLOG_LIKED_KEY + id;
        Set<String> topUserIds = stringRedisTemplate.opsForZSet().reverseRange(key, 0, LIKES_PREVIEW_SIZE - 1);
        if (topUserIds == null || topUserIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> ids = topUserIds.stream().map(Long::valueOf).toList();
        Map<Long, User> userMap = userService.listByIds(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<UserDTO> result = new ArrayList<>(ids.size());
        for (Long userId : ids) {
            User user = userMap.get(userId);
            if (user != null) {
                UserDTO dto = new UserDTO();
                dto.setId(user.getId());
                dto.setNickName(user.getNickName());
                dto.setIcon(user.getIcon());
                result.add(dto);
            }
        }
        return result;
    }

    @Override
    public List<Blog> queryMyBlog(Long userId, Integer current) {
        List<Blog> records = query()
                .eq("user_id", userId)
                .page(new Page<>(normalizePage(current), SystemConstants.MAX_PAGE_SIZE))
                .getRecords();
        fillIsLike(records, userId);
        return records;
    }

    @Override
    public List<Blog> queryHotBlog(Integer current, Long userId) {
        Page<Blog> page = query()
                .orderByDesc("liked")
                .orderByDesc("id")
                .page(new Page<>(normalizePage(current), SystemConstants.MAX_PAGE_SIZE));
        List<Blog> records = page.getRecords();
        if (records.isEmpty()) {
            return records;
        }
        Set<Long> userIds = records.stream().map(Blog::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = userService.listByIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        records.forEach(blog -> {
            User user = userMap.get(blog.getUserId());
            if (user != null) {
                blog.setName(user.getNickName());
                blog.setIcon(user.getIcon());
            }
        });
        fillIsLike(records, userId);
        return records;
    }

    private boolean isLiked(Long blogId, Long userId) {
        if (userId == null) {
            return false;
        }
        Double score = stringRedisTemplate.opsForZSet()
                .score(RedisConstants.BLOG_LIKED_KEY + blogId, userId.toString());
        return score != null;
    }

    private void fillIsLike(List<Blog> blogs, Long userId) {
        if (userId == null) {
            return;
        }
        for (Blog blog : blogs) {
            blog.setIsLike(isLiked(blog.getId(), userId));
        }
    }

    private int normalizePage(Integer current) {
        return current == null || current < 1 ? 1 : current;
    }
}
