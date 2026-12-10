// 将报告的论点、引用和核验信息组织成 Markdown。导出时对正文做转义，引用编号由程序生成。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import org.springframework.stereotype.Component;

@Component
public class ReportMarkdown {
  public String render(Detail report) {
    return render(report, null);
  }

  public String render(Detail report, Revision revision) {
    Draft content = revision == null ? report.result() : revision.content();
    StringBuilder out =
        new StringBuilder("# ")
            .append(escape(content.title()))
            .append("\n\n> ")
            .append(escape(reviewLabel(revision)))
            .append("\n\n研究问题：")
            .append(escape(report.snapshot().question()))
            .append("\n\n");
    if (revision != null)
      out.append("修订说明：")
          .append(escape(revision.note()))
          .append("\n\n记录时间：")
          .append(revision.createdAt())
          .append("\n\n");
    for (var section : content.sections()) {
      out.append("## ").append(escape(section.heading())).append("\n\n");
      for (var claim : section.claims()) {
        out.append("- ").append(escape(claim.text()));
        for (long id : claim.evidenceIds())
          out.append(" [证据 #").append(id).append("](#evidence-").append(id).append(")");
        out.append("\n");
      }
      out.append("\n");
    }
    out.append("## 局限与待核验\n\n");
    for (String item : content.limitations()) out.append("- ").append(escape(item)).append("\n");
    out.append("\n## 冻结证据\n\n");
    for (var frozen : report.snapshot().evidence()) {
      var card = frozen.card();
      out.append("<a id=\"evidence-")
          .append(card.id())
          .append("\"></a>\n\n### 证据 #")
          .append(card.id())
          .append(" · 版本 ")
          .append(card.version())
          .append("\n\n")
          .append(escape(frozen.filename()))
          .append(" · ")
          .append(card.startMs())
          .append("–")
          .append(card.endMs())
          .append(" ms · ")
          .append(card.source())
          .append(card.sourceVersion()==null?"":" · 字幕版本 "+escape(card.sourceVersion()))
          .append("\n\n")
          .append(escape(card.quote()))
          .append("\n\n批注：")
          .append(escape(card.note()))
          .append("\n\n原文SHA256：")
          .append(card.quoteHash())
          .append("\n\n");
    }
    return out.toString();
  }

  static String reviewLabel(Revision revision) {
    if (revision == null) return "AI研究草稿：引用编号已校验，结论仍须人工核验。时间为片段区间。";
    return "人工修订版本 "
        + revision.number()
        + " · "
        + ("CONFIRMED".equals(revision.status()) ? "账户所有者已标记核验" : "待人工核验")
        + "。确认仅适用于本版本，不代表机器证明结论真实。时间为片段区间。";
  }

  private String escape(String text) {
    return text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\\", "\\\\")
        .replace("[", "\\[")
        .replace("]", "\\]")
        .replace("`", "\\`")
        .replace("*", "\\*")
        .replace("_", "\\_")
        .replace("#", "\\#")
        .replace("\r", "")
        .replace("\n", " ");
  }
}
