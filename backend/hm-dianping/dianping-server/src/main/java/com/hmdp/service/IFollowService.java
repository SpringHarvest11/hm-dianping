package com.hmdp.service;

import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Follow;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
public interface IFollowService extends IService<Follow> {

    /**
     * 关注或取关指定用户，关注关系同步写入数据库和 Redis 集合。
     */
    void follow(Long userId, Long followUserId, Boolean isFollow);

    /**
     * 判断用户是否关注了目标用户。
     */
    boolean isFollowed(Long userId, Long followUserId);

    /**
     * 查询当前用户与目标用户共同关注的用户列表。
     */
    List<UserDTO> queryCommonFollows(Long userId, Long otherUserId);

    /**
     * 查询用户关注的全部用户 id。
     */
    List<Long> queryFollowedUserIds(Long userId);

    /**
     * 查询关注指定用户的全部粉丝 id。
     */
    List<Long> queryFollowerIds(Long followUserId);
}
