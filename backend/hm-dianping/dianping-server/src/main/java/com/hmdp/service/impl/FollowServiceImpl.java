package com.hmdp.service.impl;

import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Follow;
import com.hmdp.entity.User;
import com.hmdp.exception.BizException;
import com.hmdp.mapper.FollowMapper;
import com.hmdp.service.IFollowService;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
public class FollowServiceImpl extends ServiceImpl<FollowMapper, Follow> implements IFollowService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private IUserService userService;

    @Override
    public void follow(Long userId, Long followUserId, Boolean isFollow) {
        if (isFollow == null) {
            throw new BizException("关注状态不能为空");
        }
        if (userId.equals(followUserId)) {
            throw new BizException("不能关注自己");
        }
        String key = RedisConstants.FOLLOW_KEY + userId;
        String member = followUserId.toString();
        if (isFollow) {
            if (userService.getById(followUserId) == null) {
                throw new BizException("用户不存在");
            }
            boolean exists = lambdaQuery()
                    .eq(Follow::getUserId, userId)
                    .eq(Follow::getFollowUserId, followUserId)
                    .exists();
            if (!exists) {
                save(new Follow().setUserId(userId).setFollowUserId(followUserId));
            }
            stringRedisTemplate.opsForSet().add(key, member);
        } else {
            lambdaUpdate()
                    .eq(Follow::getUserId, userId)
                    .eq(Follow::getFollowUserId, followUserId)
                    .remove();
            stringRedisTemplate.opsForSet().remove(key, member);
        }
    }

    @Override
    public boolean isFollowed(Long userId, Long followUserId) {
        return lambdaQuery()
                .eq(Follow::getUserId, userId)
                .eq(Follow::getFollowUserId, followUserId)
                .exists();
    }

    @Override
    public List<UserDTO> queryCommonFollows(Long userId, Long otherUserId) {
        Set<String> commonIds = stringRedisTemplate.opsForSet()
                .intersect(RedisConstants.FOLLOW_KEY + userId, RedisConstants.FOLLOW_KEY + otherUserId);
        if (commonIds == null || commonIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> ids = commonIds.stream().map(Long::valueOf).toList();
        Map<Long, User> userMap = userService.listByIds(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return ids.stream()
                .map(userMap::get)
                .filter(Objects::nonNull)
                .map(user -> {
                    UserDTO dto = new UserDTO();
                    dto.setId(user.getId());
                    dto.setNickName(user.getNickName());
                    dto.setIcon(user.getIcon());
                    return dto;
                })
                .toList();
    }

    @Override
    public List<Long> queryFollowedUserIds(Long userId) {
        return lambdaQuery()
                .eq(Follow::getUserId, userId)
                .list()
                .stream()
                .map(Follow::getFollowUserId)
                .toList();
    }

    @Override
    public List<Long> queryFollowerIds(Long followUserId) {
        return lambdaQuery()
                .eq(Follow::getFollowUserId, followUserId)
                .list()
                .stream()
                .map(Follow::getUserId)
                .toList();
    }
}
