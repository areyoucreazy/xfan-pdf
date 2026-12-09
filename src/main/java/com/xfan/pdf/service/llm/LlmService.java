package com.xfan.pdf.service.llm;

/**
 * 大模型后处理能力抽象接口。
 *
 * <p>对应设计文档 §4.6：OCR 负责「把字读出来」，大模型负责「让内容通顺可用」
 * —— 纠错、断行拼接、段落还原、标题层级整理。</p>
 */
public interface LlmService {

    /**
     * 对 OCR 原始文本做后处理。
     *
     * <p>实现必须<b>降级</b>：调用失败时返回 null 而不是抛异常，
     * 由上层回退到原始 OCR 文本，不中断主流程。</p>
     *
     * @param rawText OCR 原始文本
     * @return 处理后的文本；失败返回 null
     */
    String polishOcrText(String rawText);

    /**
     * 按给定的提示词做一次「抽取」调用，返回模型的原始回答。
     *
     * <p>和 {@link #polishOcrText(String)} 分开是因为用途不同：
     * 一个是「让文字通顺」，一个是「要结构化的答案」。
     * 抽取的失败处理也不同 —— 调用方需要区分「没抽到」和「调用失败」，
     * 所以这里返回 null 表示失败，由调用方决定降级策略。</p>
     *
     * @param systemPrompt 系统提示词
     * @param userMessage  用户消息（要抽取的原文）
     * @return 模型回答；失败返回 null
     */
    String extractField(String systemPrompt, String userMessage);
}
