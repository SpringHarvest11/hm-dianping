package com.hmdp.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.ScrollResult;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Blog;
import com.hmdp.entity.User;
import com.hmdp.exception.BizException;
import com.hmdp.mapper.BlogMapper;
import com.hmdp.service.IBlogService;
import com.hmdp.service.IFollowService;
import com.hmdp.service.IShopService;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.SystemConstants;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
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
    private IShopService shopService;

    @Resource
    private IFollowService followService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Long saveBlog(Blog blog, Long userId) {
        if (blog.getShopId() == null) {
            throw new BizException("请选择关联商户");
        }
        if (shopService.getById(blog.getShopId()) == null) {
            throw new BizException("关联的商户不存在");
        }
        blog.setUserId(userId);
        save(blog);
        pushToFollowerFeeds(blog);
        return blog.getId();
    }

    private void pushToFollowerFeeds(Blog blog) {
        List<Long> followerIds = followService.queryFollowerIds(blog.getUserId());
        if (followerIds.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        String member = blog.getId().toString();
        for (Long followerId : followerIds) {
            stringRedisTemplate.opsForZSet()
                    .add(RedisConstants.FEED_KEY + followerId, member, now);
        }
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

    @Override
    public List<Blog> queryBlogOfUser(Long userId, Integer current, Long viewerId) {
        List<Blog> records = query()
                .eq("user_id", userId)
                .page(new Page<>(normalizePage(current), SystemConstants.MAX_PAGE_SIZE))
                .getRecords();
        fillIsLike(records, viewerId);
        return records;
    }

    @Override
    public ScrollResult queryBlogOfFollow(Long max, Integer offset, Long userId) {
        int start = offset == null || offset < 0 ? 0 : offset;
        Set<ZSetOperations.TypedTuple<String>> tuples = stringRedisTemplate.opsForZSet()
                .reverseRangeByScoreWithScores(RedisConstants.FEED_KEY + userId,
                        0, max, start, SystemConstants.MAX_PAGE_SIZE);
        ScrollResult result = new ScrollResult();
        if (tuples == null || tuples.isEmpty()) {
            result.setList(Collections.emptyList());
            result.setMinTime(max);
            result.setOffset(0);
            return result;
        }

        List<Long> ids = new ArrayList<>(tuples.size());
        long minTime = 0;
        int nextOffset = 1;
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            ids.add(Long.valueOf(tuple.getValue()));
            long time = tuple.getScore().longValue();
            if (time == minTime) {
                nextOffset++;
            } else {
                minTime = time;
                nextOffset = 1;
            }
        }
        // minTime 与 max 相同说明当前页仍停留在同一时间戳分组，偏移量需累加
        nextOffset = minTime == max ? nextOffset + start : nextOffset;

        Map<Long, Blog> blogMap = listByIds(ids).stream()
                .collect(Collectors.toMap(Blog::getId, Function.identity()));
        Set<Long> authorIds = blogMap.values().stream()
                .map(Blog::getUserId)
                .collect(Collectors.toSet());
        Map<Long, User> userMap = authorIds.isEmpty() ? Collections.emptyMap()
                : userService.listByIds(authorIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<Blog> blogs = new ArrayList<>(ids.size());
        for (Long id : ids) {
            Blog blog = blogMap.get(id);
            if (blog == null) {
                continue;
            }
            User author = userMap.get(blog.getUserId());
            if (author != null) {
                blog.setName(author.getNickName());
                blog.setIcon(author.getIcon());
            }
            blog.setIsLike(isLiked(id, userId));
            blogs.add(blog);
        }

        result.setList(blogs);
        result.setMinTime(minTime);
        result.setOffset(nextOffset);
        return result;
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
