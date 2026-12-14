package com.library.agent.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.library.agent.entity.Ticket;
import com.library.agent.entity.TicketLog;
import com.library.agent.entity.TicketPriority;
import com.library.agent.entity.TicketStatus;
import com.library.agent.repository.TicketLogRepository;
import com.library.agent.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("工单工具测试")
class TicketToolTest {

    @Autowired
    private TicketTool ticketTool;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TicketLogRepository ticketLogRepository;

    @BeforeEach
    void clean() {
        ticketLogRepository.deleteAll();
        ticketRepository.deleteAll();
    }

    private Ticket saveTicket(String no, TicketStatus status, String reporter, String assignee) {
        Ticket t = new Ticket(no, "测试工单", "详情", "硬件", TicketPriority.P2, status, reporter, "A-001");
        t.setAssigneeName(assignee);
        Ticket saved = ticketRepository.save(t);
        ticketLogRepository.save(new TicketLog(saved, TicketLog.Action.CREATE, reporter, "提交工单：测试"));
        return saved;
    }

    @Test
    @DisplayName("查询：非法单号 / 查无此单 / 查到的工单带流转记录")
    void queryTicket_shouldValidateAndFormat() {
        assertTrue(ticketTool.queryTicket("").startsWith("查询失败"));
        assertTrue(ticketTool.queryTicket("ABC-123").startsWith("查询失败"));
        assertTrue(ticketTool.queryTicket("IT-2026-999999").contains("没有找到工单"));

        saveTicket("IT-2026-000001", TicketStatus.IN_PROGRESS, "张三", "李四");
        String detail = ticketTool.queryTicket("IT-2026-000001");
        assertTrue(detail.contains("【工单详情】"));
        assertTrue(detail.contains("IT-2026-000001"));
        assertTrue(detail.contains("【流转记录】"));
    }

    @Test
    @DisplayName("创建：成功创建后可查询、可列出、可升级")
    void createTicket_shouldCreateAndBeQueryable() {
        String created = ticketTool.createTicket("打印机卡纸", "三楼打印机卡纸", "硬件", "张三", "A-001");
        assertTrue(created.contains("已创建工单 IT-"));
        String no = created.substring(created.indexOf("已创建工单 ") + 6, created.indexOf("\n")).trim();

        String detail = ticketTool.queryTicket(no);
        assertTrue(detail.contains("打印机卡纸"));

        String mine = ticketTool.listMyTickets("张三");
        assertTrue(mine.contains(no));

        String escalated = ticketTool.escalateTicket(no, "影响扩大", "张三");
        assertTrue(escalated.contains("已从「中」升级到「高」"));
    }

    @Test
    @DisplayName("创建：参数校验失败时返回可读提示")
    void createTicket_shouldRejectInvalidParams() {
        assertTrue(ticketTool.createTicket(" ", "d", "硬件", "张三", null).startsWith("创建失败"));
        assertTrue(ticketTool.createTicket("t", "d".repeat(2001), "硬件", "张三", null).startsWith("创建失败"));
        assertTrue(ticketTool.createTicket("t", "d", "硬件", " ", null).startsWith("创建失败"));
        assertTrue(ticketTool.createTicket("t", "d", "硬件", "名".repeat(51), null).startsWith("创建失败"));
    }

    @Test
    @DisplayName("我的工单：空姓名 / 超长姓名 / 查无记录")
    void listMyTickets_shouldValidateAndHandleEmpty() {
        assertTrue(ticketTool.listMyTickets(" ").contains("请提供提交人姓名"));
        assertTrue(ticketTool.listMyTickets("名".repeat(51)).contains("请控制在"));
        assertTrue(ticketTool.listMyTickets("张三").contains("名下没有工单记录"));
    }

    @Test
    @DisplayName("升级：参数校验、查无此单、无权限、终态、已最高优先级")
    void escalateTicket_shouldValidateAndReject() {
        assertTrue(ticketTool.escalateTicket("", "r", "张三").startsWith("升级失败"));
        assertTrue(ticketTool.escalateTicket("IT-2026-000001", " ", "张三").startsWith("升级失败"));
        assertTrue(ticketTool.escalateTicket("IT-2026-000001", "r", " ").startsWith("升级失败"));
        assertTrue(ticketTool.escalateTicket("IT-2026-999999", "r", "张三").contains("没有找到工单"));

        saveTicket("IT-2026-000002", TicketStatus.OPEN, "张三", null);
        assertTrue(ticketTool.escalateTicket("IT-2026-000002", "r", "王五").startsWith("无权限"));

        saveTicket("IT-2026-000003", TicketStatus.CLOSED, "张三", null);
        assertTrue(ticketTool.escalateTicket("IT-2026-000003", "r", "张三").contains("不能再升级"));

        Ticket p0 = new Ticket("IT-2026-000004", "紧急工单", "d", "业务中断",
                TicketPriority.P0, TicketStatus.OPEN, "张三", null);
        ticketRepository.save(p0);
        assertTrue(ticketTool.escalateTicket("IT-2026-000004", "r", "张三").contains("已经是最高优先级"));
    }

    @Test
    @DisplayName("解决：参数校验、无权限、非法流转、成功解决")
    void resolveTicket_shouldValidateAndTransition() {
        assertTrue(ticketTool.resolveTicket("", "s", "李四").startsWith("操作失败"));
        assertTrue(ticketTool.resolveTicket("IT-2026-000001", " ", "李四").startsWith("操作失败"));
        assertTrue(ticketTool.resolveTicket("IT-2026-000001", "s".repeat(501), "李四").startsWith("操作失败"));
        assertTrue(ticketTool.resolveTicket("IT-2026-000001", "s", " ").startsWith("操作失败"));
        assertTrue(ticketTool.resolveTicket("IT-2026-999999", "s", "李四").contains("没有找到工单"));

        saveTicket("IT-2026-000005", TicketStatus.IN_PROGRESS, "张三", "李四");
        assertTrue(ticketTool.resolveTicket("IT-2026-000005", "s", "王五").startsWith("无权限"));

        saveTicket("IT-2026-000006", TicketStatus.OPEN, "张三", null);
        assertTrue(ticketTool.resolveTicket("IT-2026-000006", "s", "李四").contains("不能直接改为"));

        String resolved = ticketTool.resolveTicket("IT-2026-000005", "重启服务后恢复", "李四");
        assertTrue(resolved.contains("已标记为解决"));

        Ticket after = ticketRepository.findByTicketNo("IT-2026-000005").orElseThrow();
        assertEquals(TicketStatus.RESOLVED, after.getStatus());

        String detail = ticketTool.queryTicket("IT-2026-000005");
        assertTrue(detail.contains("重启服务后恢复"));
    }
}
