package com.hmdp.controller;


import com.hmdp.context.UserHolder;
import com.hmdp.result.Result;
import com.hmdp.service.IFollowService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author nie
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/follow")
public class FollowController {

    @Resource
    private IFollowService followService;

    @PutMapping("/{id}/{isFollow}")
    public Result follow(@PathVariable("id") Long followUserId,
                         @PathVariable("isFollow") Boolean isFollow) {
        followService.follow(UserHolder.getUser().getId(), followUserId, isFollow);
        return Result.ok();
    }

    @GetMapping("/or/not/{id}")
    public Result isFollowed(@PathVariable("id") Long followUserId) {
        return Result.ok(followService.isFollowed(UserHolder.getUser().getId(), followUserId));
    }

    @GetMapping("/common/{id}")
    public Result queryCommonFollows(@PathVariable("id") Long otherUserId) {
        return Result.ok(followService.queryCommonFollows(UserHolder.getUser().getId(), otherUserId));
    }
}
