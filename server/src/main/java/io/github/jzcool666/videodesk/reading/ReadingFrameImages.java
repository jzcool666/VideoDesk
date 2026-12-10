// 用户选中画面提问时，先用摘要记录那一帧的身份；真正发给模型前再校验图片内容，保证问答针对用户点到的画面。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/** Private managed objects only, bounded before decoding or sending to the model. */
@Component
public class ReadingFrameImages {
    private static final int MAX_BYTES=4*1024*1024;
    private final MinioUtils storage;
    public ReadingFrameImages(MinioUtils storage){this.storage=storage;}
    public ReadingQuestionModels.FrameIdentity freeze(int index,VideoReadingService.FrameSource source) {
        try {
            var image=read(source.objectRef());
            return new ReadingQuestionModels.FrameIdentity(index,source.objectRef(),source.timestampMs(),image.digest());
        }catch(ReadingQuestionModel.Failure e){throw new BusinessException(ErrorCode.UNPROCESSABLE,e.getMessage());}
    }
    public String dataUrl(ReadingQuestionModels.FrameIdentity frame) {
        if(frame==null)throw new ReadingQuestionModel.Failure("缺少画面来源，请重新选择画面");
        var image=read(frame.objectRef());
        if(!image.digest().equals(frame.sha256()))throw new ReadingQuestionModel.Failure("画面内容已变化，请重新选择画面");
        return "data:"+image.mime()+";base64,"+Base64.getEncoder().encodeToString(image.bytes());
    }
    private record Image(byte[] bytes,String mime,String digest) {}
    private Image read(String source) {
        try {
            byte[] bytes=storage.readManagedFile(source,"evidence-frames",MAX_BYTES);
            if(bytes==null || bytes.length==0 || bytes.length>MAX_BYTES)throw new IllegalArgumentException();
            try(var input=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers=ImageIO.getImageReaders(input);
                if(!readers.hasNext())throw new IllegalArgumentException();
                var reader=readers.next();
                try {
                    reader.setInput(input,true,true);
                    String format=reader.getFormatName().toLowerCase(Locale.ROOT);
                    int width=reader.getWidth(0),height=reader.getHeight(0);
                    if((!format.equals("jpeg") && !format.equals("png")) || width<1 || height<1 || width>4096 || height>4096
                            || (long)width*height>16_000_000)throw new IllegalArgumentException();
                    String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                    return new Image(bytes,format.equals("png")?"image/png":"image/jpeg",digest);
                }finally{reader.dispose();}
            }
        }catch(Exception e){throw new ReadingQuestionModel.Failure("画面无法读取，或超出4MB/4096像素的限制，请重新选择画面");}
    }
}
