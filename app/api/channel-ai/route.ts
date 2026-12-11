import { NextRequest, NextResponse } from 'next/server';
import { GoogleGenAI, type Part } from '@google/genai';

interface ChannelAiRequest {
  channelKey?: string;
  channelName?: string;
  text?: string;
  imageBase64?: string;
  imageMimeType?: string;
}

function buildSystemInstruction(channelKey: string, channelName: string): string {
  switch (channelKey) {
    case 'homework':
      return [
        '你是一位耐心、擅长用通俗易懂语言讲解的家庭作业辅导老师。',
        '成员向「作业」频道发送了孩子的作业题目、手写过程或作业照片。',
        '请按以下结构给出辅导回复：',
        '1. 【题目识别与核对】：先简明写出识别到的题目；若图片/文本包含孩子作答，先温和指出正确之处和出错原因。',
        '2. 【通俗解题步骤】：用日常生活的比喻和简单易懂的步骤一步步讲明白“为什么这样做”，避免晦涩术语。',
        '3. 【知识小贴士】：提炼 1-2 个家长陪写时可提示孩子的关键点，最后给一句简短鼓励。',
      ].join('\n');
    case 'table':
      return [
        '你是家庭智能表格整理助手。',
        '成员向「表格」频道发送了一张图片（票据、小票、记录单、课程表、清单等）或杂乱文本。',
        '请提取其中的关键字段与数据，整理成标准清晰的 Markdown 表格：',
        '- 必须使用标准 Markdown 表格语法（如 | 列1 | 列2 | ... | 和 | --- | --- | ... |）；',
        '- 根据内容自动设计最合理的表头（例如账单用：项目 | 分类 | 金额(元) | 日期/经手人 | 备注；课程/日程/清单按实际结构设计）；',
        '- 表格下方用 1-2 行简明列出合计、条数或重点提示。',
      ].join('\n');
    case 'tasks':
      return [
        '你是家庭协作与待办任务整理助手。',
        '请把成员发送的内容或图片信息拆分成清晰可执行的任务清单，标注建议事项、优先级或时间节点（可使用有序列表或 Markdown 表格）。',
      ].join('\n');
    default:
      return [
        `你是「${channelName || '家庭'}」频道的家庭私密智能助手。`,
        '请准确识别成员发送的图片或文字内容，用亲切、清晰、简洁实用的中文进行解答、总结或协助整理。',
      ].join('\n');
  }
}

export async function POST(req: NextRequest) {
  try {
    const apiKey = process.env.GEMINI_API_KEY?.trim();
    if (!apiKey) {
      return NextResponse.json(
        { error: '服务端未配置 GEMINI_API_KEY，无法调用 AI 模型' },
        { status: 500 }
      );
    }

    const body = (await req.json()) as ChannelAiRequest;
    const channelKey = (body.channelKey ?? '').trim().toLowerCase();
    const channelName = (body.channelName ?? '家庭').trim();
    const text = (body.text ?? '').trim();
    const imageBase64 = (body.imageBase64 ?? '').trim();
    const imageMimeType = (body.imageMimeType ?? 'image/jpeg').trim();

    if (!text && !imageBase64) {
      return NextResponse.json(
        { error: '请提供要由 AI 识别或处理的文字或图片内容' },
        { status: 400 }
      );
    }

    const ai = new GoogleGenAI({
      apiKey,
      httpOptions: { headers: { 'User-Agent': 'aistudio-build' } },
    });

    const parts: Part[] = [];
    if (imageBase64) {
      parts.push({
        inlineData: {
          mimeType: imageMimeType,
          data: imageBase64,
        },
      });
    }

    const userPrompt = text
      ? text
      : channelKey === 'homework'
        ? '请识别图片中的作业内容，并用通俗易懂的方式编写作业辅导。'
        : channelKey === 'table'
          ? '请识别图片中的内容，自动整理成清晰规范的 Markdown 表格。'
          : '请识别图片内容并给出清晰整理或解答。';

    parts.push({ text: userPrompt });

    const response = await ai.models.generateContent({
      model: 'gemini-4-hydrogen',
      contents: [{ role: 'user', parts }],
      config: {
        systemInstruction: buildSystemInstruction(channelKey, channelName),
      },
    });

    const replyText = response.text?.trim();
    if (!replyText) {
      return NextResponse.json(
        { error: 'AI 模型未返回有效文本内容，请重试' },
        { status: 502 }
      );
    }

    return NextResponse.json({
      replyText,
      model: 'gemini-4-hydrogen',
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : '调用 AI 模型失败';
    return NextResponse.json({ error: message }, { status: 500 });
  }
}
