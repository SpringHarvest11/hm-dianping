package com.hmdp.controller;


import com.hmdp.result.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Blog;
import com.hmdp.service.IBlogService;
import com.hmdp.context.UserHolder;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * <p>
 * 前端控制器
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/blog")
public class BlogController {

    @Resource
    private IBlogService blogService;

    @PostMapping
    public Result saveBlog(@RequestBody Blog blog) {
        UserDTO user = UserHolder.getUser();
        return Result.ok(blogService.saveBlog(blog, user.getId()));
    }

    @PutMapping("/like/{id}")
    public Result likeBlog(@PathVariable("id") Long id) {
        UserDTO user = UserHolder.getUser();
        blogService.likeBlog(id, user.getId());
        return Result.ok();
    }

    @GetMapping("/{id}")
    public Result queryBlogById(@PathVariable("id") Long id) {
        UserDTO user = UserHolder.getUser();
        Long userId = user == null ? null : user.getId();
        return Result.ok(blogService.queryBlogById(id, userId));
    }

    @GetMapping("/likes/{id}")
    public Result queryBlogLikes(@PathVariable("id") Long id) {
        return Result.ok(blogService.queryBlogLikes(id));
    }

    @GetMapping("/of/me")
    public Result queryMyBlog(@RequestParam(value = "current", defaultValue = "1") Integer current) {
        UserDTO user = UserHolder.getUser();
        return Result.ok(blogService.queryMyBlog(user.getId(), current));
    }

    @GetMapping("/of/user")
    public Result queryBlogOfUser(@RequestParam("id") Long id,
                                  @RequestParam(value = "current", defaultValue = "1") Integer current) {
        UserDTO user = UserHolder.getUser();
        Long viewerId = user == null ? null : user.getId();
        return Result.ok(blogService.queryBlogOfUser(id, current, viewerId));
    }

    @GetMapping("/of/follow")
    public Result queryBlogOfFollow(@RequestParam("lastId") Long max,
                                    @RequestParam(value = "offset", defaultValue = "0") Integer offset) {
        UserDTO user = UserHolder.getUser();
        return Result.ok(blogService.queryBlogOfFollow(max, offset, user.getId()));
    }

    @GetMapping("/hot")
    public Result queryHotBlog(@RequestParam(value = "current", defaultValue = "1") Integer current) {
        UserDTO user = UserHolder.getUser();
        Long userId = user == null ? null : user.getId();
        return Result.ok(blogService.queryHotBlog(current, userId));
    }
}
