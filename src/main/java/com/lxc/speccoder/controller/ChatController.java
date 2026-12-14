package com.lxc.speccoder.controller;


import com.lxc.speccoder.assistant.*;
import com.lxc.speccoder.service.CodingAssistantService;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController {

    @Autowired
    private CodingAssistantService codingAssistantService;

    @Autowired
    private BAAssistant baAssistant;

    @Autowired
    private TSEAssistant tseAssistant;

    @Autowired
    private TDDAssistant tddAssistant;

//    @Autowired
//    private DevAssistant devAssistant;

    @GetMapping("/chat")
    public String chat(@RequestParam(value = "message",defaultValue = "介绍下你自己") String message){
        try{
            MDC.put("aiServiceName","BAAssistant");
            MDC.put("conversationId", "story-ba");
            return baAssistant.BAMessage("story-ba", message).analysis();
        }finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    @GetMapping("/tse")
    public String tseChat(){
        try{
            MDC.put("aiServiceName","TSEAssistant");
            MDC.put("conversationId", "story-tse");
            return tseAssistant.TSEMessage("story-tse").filePath();
        }finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    @GetMapping("/tdd")
    public String tddChat(){
        try{
            MDC.put("aiServiceName","TDDAssistant");
            MDC.put("conversationId", "story-tdd");
            return tddAssistant.TDDMessage("story-tdd").todos().toString();
        }finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    @GetMapping("/dev")
    public String devChat(@RequestParam(value = "message",defaultValue = "序号：6；用例名称：G_a_less_than_b_W_call_subtract_T_return_zero；分类：边界；级别：P0；标签：#自动化 #独立 #可重复 #边界；Given：后端减法端点可用，a=3、b=5，差为负；When：以 GET 请求调用 /api/calculator/subtract?a=3&b=5；Then：返回 HTTP 200，code=200、data=0；自动化断言点：断言 HTTP=200 且 data=0；独立性设计：用例内构造请求并独立断言；无持久化数据；可重复性设计：固定输入 + 纯内存运算，重复执行结果一致；关联需求/契约：FR-2；spec 三-FR-2（3-5=0）；api.md 减法负结果；备注：负结果返回 0。") String message) {
        return codingAssistantService.chat("story-",message);
    }

    @GetMapping("/implement")
    public String implementChat(@RequestParam(value = "message",defaultValue = "序号：6；用例名称：G_a_less_than_b_W_call_subtract_T_return_zero；分类：边界；级别：P0；标签：#自动化 #独立 #可重复 #边界；Given：后端减法端点可用，a=3、b=5，差为负；When：以 GET 请求调用 /api/calculator/subtract?a=3&b=5；Then：返回 HTTP 200，code=200、data=0；自动化断言点：断言 HTTP=200 且 data=0；独立性设计：用例内构造请求并独立断言；无持久化数据；可重复性设计：固定输入 + 纯内存运算，重复执行结果一致；关联需求/契约：FR-2；spec 三-FR-2（3-5=0）；api.md 减法负结果；备注：负结果返回 0。") String message) {
        return codingAssistantService.chat("story-","实现任务「" + message + "」的最小代码，使其通过单元测试");
    }
}
