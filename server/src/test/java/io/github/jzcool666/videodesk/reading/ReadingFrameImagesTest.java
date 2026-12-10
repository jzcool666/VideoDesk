// 给画面提问提供正常、缺失和过大的图片，核对冻结的摘要、时间以及发给模型的实际图片形式。
package io.github.jzcool666.videodesk.reading;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ReadingFrameImagesTest {
    MinioUtils storage=mock(MinioUtils.class);
    ReadingFrameImages images=new ReadingFrameImages(storage);
    String source="http://storage/bucket/evidence-frames/image.png";
    byte[] png(int width,int height)throws Exception {
        var output=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB),"png",output);return output.toByteArray();
    }
    @Test void freezesActualBytesAndTimestampAndProducesBase64NotAnExternalUrl()throws Exception {
        when(storage.readManagedFile(source,"evidence-frames",4*1024*1024)).thenReturn(png(30,20));
        var frozen=images.freeze(2,new VideoReadingService.FrameSource(source,7345L));
        assertEquals(7345L,frozen.timestampMs());assertEquals(64,frozen.sha256().length());
        assertTrue(images.dataUrl(frozen).startsWith("data:image/png;base64,"));
        when(storage.readManagedFile(source,"evidence-frames",4*1024*1024)).thenReturn(png(31,20));
        assertThrows(ReadingQuestionModel.Failure.class,()->images.dataUrl(frozen));
    }
    @Test void invalidHugeAndMissingImagesAreRejectedBeforeAnyModelCall()throws Exception {
        for(byte[] data:new byte[][]{new byte[0],"not an image".getBytes(),new byte[4*1024*1024+1],png(4097,1)}) {
            when(storage.readManagedFile(source,"evidence-frames",4*1024*1024)).thenReturn(data);
            assertThrows(io.github.jzcool666.videodesk.exception.BusinessException.class,()->images.freeze(0,new VideoReadingService.FrameSource(source,null)));
        }
    }
}
