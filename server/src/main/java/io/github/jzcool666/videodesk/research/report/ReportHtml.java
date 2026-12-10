// 把一份报告及其引用渲染为可交付的 HTML。正文和批注须经转义后嵌入文档，以文字形式展示。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import org.springframework.stereotype.Component;

/** Standalone document: user/model input is always text, never executable markup. */
@Component
public class ReportHtml {
  public String render(Detail report, Revision revision) {
    var content = revision == null ? report.result() : revision.content();
    var out =
        new StringBuilder("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
            .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            .append(
                "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none';"
                    + " style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'\">")
            .append("<title>")
            .append(escape(content.title()))
            .append("</title>")
            .append(
                "<style>body{max-width:900px;margin:40px auto;padding:0 24px;font:16px/1.8"
                    + " system-ui,sans-serif;color:#182a20}h1,h2,h3{line-height:1.4}blockquote{white-space:pre-wrap;border-left:4px"
                    + " solid"
                    + " #73965e;padding:12px;background:#f2f6ef}.notice{padding:16px;background:#fff6d9}a{color:#245b24}article{border-top:1px"
                    + " solid"
                    + " #bbb;margin-top:24px}p,li{overflow-wrap:anywhere;white-space:pre-wrap}@media"
                    + " print{body{margin:0;max-width:none}a{color:inherit}}</style>")
            .append("</head><body><h1>")
            .append(escape(content.title()))
            .append("</h1><p class=\"notice\">")
            .append(escape(ReportMarkdown.reviewLabel(revision)))
            .append("</p><p>研究问题：")
            .append(escape(report.snapshot().question()))
            .append("</p>");
    if (revision != null)
      out.append("<p>修订说明：")
          .append(escape(revision.note()))
          .append("</p><p>记录时间：")
          .append(revision.createdAt())
          .append("</p>");
    for (var section : content.sections()) {
      out.append("<section><h2>").append(escape(section.heading())).append("</h2><ul>");
      for (var claim : section.claims()) {
        out.append("<li>").append(escape(claim.text()));
        for (long id : claim.evidenceIds())
          out.append(" <a href=\"#evidence-")
              .append(id)
              .append("\">证据 #")
              .append(id)
              .append("</a>");
        out.append("</li>");
      }
      out.append("</ul></section>");
    }
    out.append("<h2>局限与待核验</h2><ul>");
    for (var item : content.limitations()) out.append("<li>").append(escape(item)).append("</li>");
    out.append("</ul><h2>冻结证据</h2>");
    for (var item : report.snapshot().evidence()) {
      var card = item.card();
      out.append("<article id=\"evidence-")
          .append(card.id())
          .append("\"><h3>证据 #")
          .append(card.id())
          .append(" · 版本 ")
          .append(card.version())
          .append("</h3><p>")
          .append(escape(item.filename()))
          .append(" · ")
          .append(card.startMs())
          .append("–")
          .append(card.endMs())
          .append(" ms · ")
          .append(escape(card.source()))
          .append(card.sourceVersion()==null?"":" · 字幕版本 "+escape(card.sourceVersion()))
          .append("</p><blockquote>")
          .append(escape(card.quote()))
          .append("</blockquote><p>批注：")
          .append(escape(card.note()))
          .append("</p><p>原文SHA256：")
          .append(escape(card.quoteHash()))
          .append("</p></article>");
    }
    return out.append("</body></html>").toString();
  }

  private String escape(String value) {
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }
}
