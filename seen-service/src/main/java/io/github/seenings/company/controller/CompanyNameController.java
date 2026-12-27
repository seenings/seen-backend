package io.github.seenings.company.controller;

import io.github.seenings.common.model.R;
import io.github.seenings.common.util.ResUtils;
import io.github.seenings.company.service.CompanyNameService;
import io.github.seenings.sys.constant.PublicConstant;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 公司名称联想与词库维护接口。
 *
 * @author 池老师
 */
@Slf4j
@RestController
@AllArgsConstructor
@RequestMapping(PublicConstant.REST + "user/company-name")
public class CompanyNameController {

    /** 公司名称服务 */
    private final CompanyNameService companyNameService;

    /**
     * 按输入关键字联想公司名称；关键字为空时直接返回空列表。
     *
     * @param keyword 用户输入关键字
     * @return 匹配的公司名称列表
     */
    @GetMapping("suggest")
    public R<List<String>> suggest(@RequestParam(value = "keyword", required = false) String keyword) {
        // 调用服务匹配并返回结果
        return ResUtils.ok(companyNameService.suggest(keyword));
    }

    /**
     * 记录用户输入的公司名称：不存在时写入 Redis 并异步持久化 MySQL。
     *
     * @param companyName 用户输入的公司名称
     * @return 是否新录入
     */
    @PostMapping("record")
    public R<Boolean> record(@RequestParam("companyName") String companyName) {
        // 调用服务记录并返回是否新增
        return ResUtils.ok(companyNameService.recordUserCompany(companyName));
    }

    /**
     * 手动触发企业热搜榜刷新（定时任务同一逻辑，便于运维与验证）。
     *
     * @return 解析到的企业名称条数
     */
    @PostMapping("hot-list/refresh")
    public R<Integer> refreshHotList() {
        try {
            // 抓取、解析、落库并重建缓存
            int count = companyNameService.refreshHotList();
            // 返回刷新条数
            return ResUtils.ok(count, "企业热搜榜刷新成功");
        } catch (RuntimeException e) {
            // 抓取/解析失败时返回业务提示，保留原有词库与缓存
            log.warn("手动刷新企业热搜榜失败：{}", e.getMessage());
            return ResUtils.error(e.getMessage());
        }
    }
}
