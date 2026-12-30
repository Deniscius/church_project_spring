package com.eyram.dev.church_project_spring.documents;

import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageOptimizerTest {

    @Test
    void aSmallFileAnnouncingAHugeImageIsRefused() throws Exception {
        byte[] trap = png(8000, 8000);
        assertThat(trap.length).isLessThan(100_000);
        assertThatThrownBy(() -> ImageOptimizer.optimizeLogo(trap, "image/png", 512, 0.85f))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("trop grande");
    }

    @Test
    void aLargePhotoStillGivesALogoOfTheExpectedSize() throws Exception {
        BufferedImage logo = ImageIO.read(new ByteArrayInputStream(
                ImageOptimizer.optimizeLogo(png(4000, 2000), "image/png", 512, 0.85f).bytes()));
        assertThat(logo.getWidth()).isEqualTo(512);
        assertThat(logo.getHeight()).isBetween(255, 257);
    }

    private static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), "png", out);
        return out.toByteArray();
    }
}
