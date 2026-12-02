package com.xiaozhanke.questforge.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.xiaozhanke.questforge.model.base.BaseEntity;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 后端分层依赖与软删除架构约束门禁测试
 *
 * @author xiaozhanke
 */
@AnalyzeClasses(packages = "com.xiaozhanke.questforge", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureConstraintTest {

    @ArchTest
    static final ArchRule controller_should_not_depend_on_repository =
            noClasses()
                    .that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat().resideInAPackage("..repository..")
                    .because("Controller 必须经由 Service 访问数据层，禁止直接依赖 Repository");

    @ArchTest
    static final ArchRule service_should_not_depend_on_controller =
            noClasses()
                    .that().resideInAPackage("..service..")
                    .should().dependOnClassesThat().resideInAPackage("..controller..")
                    .because("Service 层禁止反向依赖 Controller 层");

    @ArchTest
    static final ArchRule repository_should_not_depend_on_service_or_controller =
            noClasses()
                    .that().resideInAPackage("..repository..")
                    .should().dependOnClassesThat().resideInAnyPackage("..service..", "..controller..")
                    .because("Repository 持久层禁止反向依赖 Service 或 Controller 层");

    @ArchTest
    static final ArchRule parser_should_not_depend_on_ai_credentials =
            noClasses()
                    .that().resideInAPackage("..service.parser..")
                    .should().dependOnClassesThat().haveSimpleNameContaining("UserAiCredential")
                    .because("Doc Worker 解析层严禁接触或依赖用户级 AI 凭证");

    @ArchTest
    static final ArchRule exporter_should_not_depend_on_ai_credentials =
            noClasses()
                    .that().resideInAPackage("..service.exporter..")
                    .should().dependOnClassesThat().haveSimpleNameContaining("UserAiCredential")
                    .because("文档导出适配层严禁接触或依赖用户级 AI 凭证");

    @ArchTest
    static final ArchRule base_entity_subclasses_must_declare_soft_delete =
            classes()
                    .that().areAssignableTo(BaseEntity.class)
                    .and().doNotHaveModifier(JavaModifier.ABSTRACT)
                    .should(haveValidSoftDeleteAnnotations())
                    .because("所有 BaseEntity 实体子类必须同时配置 @SQLRestriction(\"deleted = 0\") 与 @SQLDelete");

    private static ArchCondition<JavaClass> haveValidSoftDeleteAnnotations() {
        return new ArchCondition<>("配置有效的 @SQLRestriction(\"deleted = 0\") 与 @SQLDelete 注解") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                boolean hasRestriction = item.isAnnotatedWith(SQLRestriction.class)
                        && "deleted = 0".equals(item.getAnnotationOfType(SQLRestriction.class).value());
                boolean hasSqlDelete = item.isAnnotatedWith(SQLDelete.class)
                        && item.getAnnotationOfType(SQLDelete.class).sql().toLowerCase().contains("deleted = 1");

                if (!hasRestriction || !hasSqlDelete) {
                    String msg = String.format(
                            "实体类 %s 缺少有效的软删除配置 (hasRestriction=%s, hasSqlDelete=%s)",
                            item.getName(), hasRestriction, hasSqlDelete
                    );
                    events.add(SimpleConditionEvent.violated(item, msg));
                }
            }
        };
    }

}
