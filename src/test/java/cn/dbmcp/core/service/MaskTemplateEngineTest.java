package cn.dbmcp.core.service;

import cn.dbmcp.core.model.MaskTemplate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MaskTemplateEngineTest {
    private final MaskTemplateEngine engine = new MaskTemplateEngine();

    @Test
    void emailTemplateMasksSingleEmailsByLocalLength() {
        assertEquals("*@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "a@example.com"));
        assertEquals("a*@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "ab@example.com"));
        assertEquals("a*c@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "abc@example.com"));
        assertEquals("a**d@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "abcd@example.com"));
        assertEquals("85****7@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "8573217@example.com"));
        assertEquals("ab******ij@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "abcdefghij@example.com"));
    }

    @Test
    void emailTemplatePreservesLocalSeparatorsAndMasksPlusTags() {
        assertEquals("al***.***ng@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "alice.zhang@example.com"));
        assertEquals("al***_***ng@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "alice_zhang@example.com"));
        assertEquals("al***-***ng@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "alice-zhang@example.com"));
        assertEquals("al**e+**@e******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "alice+hr@example.com"));
    }

    @Test
    void emailTemplateUsesDomainSuffixHeuristicsAndKeepsDomainLead() {
        assertEquals("f*o@m***.*******.com", engine.apply(MaskTemplate.EMAIL_BASIC, "foo@mail.example.com"));
        assertEquals("f*o@e******.com.cn", engine.apply(MaskTemplate.EMAIL_BASIC, "foo@example.com.cn"));
        assertEquals("f*o@s**.****.*******.co.uk", engine.apply(MaskTemplate.EMAIL_BASIC, "foo@sub.mail.example.co.uk"));
        assertEquals("*@x*.com", engine.apply(MaskTemplate.EMAIL_BASIC, "a@x.com"));
        assertEquals("Ab**E@E******.COM.CN", engine.apply(MaskTemplate.EMAIL_BASIC, "AbCdE@Example.COM.CN"));
    }

    @Test
    void emailTemplateMasksEmbeddedEmailFragmentsInsideText() {
        assertEquals(
                "联系人: al**e@e******.com, 备用: b*b@t***.com.cn",
                engine.apply(MaskTemplate.EMAIL_BASIC, "联系人: alice@example.com, 备用: bob@test.com.cn")
        );
    }

    @Test
    void emailTemplateMasksMultipleEmailFragmentsWithinOneValue() {
        assertEquals("*@x*.com;*@y*.com", engine.apply(MaskTemplate.EMAIL_BASIC, "a@x.com;b@y.com"));
    }

    @Test
    void emailTemplateFallsBackToGenericMaskWhenNoEmailFragmentExists() {
        assertEquals("pl**n", engine.apply(MaskTemplate.EMAIL_BASIC, "plain"));
    }
}
