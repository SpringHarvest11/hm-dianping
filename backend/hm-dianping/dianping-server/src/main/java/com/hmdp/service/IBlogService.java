package com.hmdp.service;

import com.hmdp.dto.ScrollResult;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Blog;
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
public interface IBlogService extends IService<Blog> {

    /**
     * 保存探店博客并返回主键。
     */
    Long saveBlog(Blog blog, Long userId);

    /**
     * 点赞/取消点赞博客，按当前用户是否已赞切换。
     */
    void likeBlog(Long id, Long userId);

    /**
     * 查询博客详情，填充作者信息与当前用户的点赞状态。
     */
    Blog queryBlogById(Long id, Long userId);

    /**
     * 查询点赞该博客的前五个用户，按点赞时间倒序。
     */
    List<UserDTO> queryBlogLikes(Long id);

    /**
     * 分页查询指定用户的博客，并填充该用户的点赞状态。
     */
    List<Blog> queryMyBlog(Long userId, Integer current);

    /**
     * 分页查询热门博客，按点赞数降序并填充作者信息；登录时填充当前用户的点赞状态。
     */
    List<Blog> queryHotBlog(Integer current, Long userId);

    /**
     * 分页查询指定用户发布的博客，并填充当前查看用户的点赞状态。
     */
    List<Blog> queryBlogOfUser(Long userId, Integer current, Long viewerId);

    /**
     * 滚动分页查询当前用户的关注收件箱，按发布时间倒序。
     *
     * @param max    上次返回的 minTime，首次传当前时间戳
     * @param offset 上次返回的 offset，首次传 0
     */
    ScrollResult queryBlogOfFollow(Long max, Integer offset, Long userId);
}
