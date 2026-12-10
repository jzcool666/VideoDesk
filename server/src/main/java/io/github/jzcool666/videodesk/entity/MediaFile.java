// 数据库中的视频记录。
// filePath 指向文件内容，userId 记录归属，transcriptText 和 aiSummary 分别保存转写与分析摘要。
package io.github.jzcool666.videodesk.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("media_files")
public class MediaFile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String filename;
    private String displayName;
    private String status;
    private String filePath;
    private String contentHash;

    private String aiSummary;
    private String transcriptText;
    private String coverUrl;

    private LocalDateTime uploadTime;
}
