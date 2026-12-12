package com.campuseats;

import static org.junit.jupiter.api.Assertions.*;

import com.campuseats.infra.Db;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

class ArchitectureBoundaryTest {
  @Test
  void controllersCannotOwnDatabaseAccess() throws ClassNotFoundException {
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    var controllers = scanner.findCandidateComponents("com.campuseats.web");
    assertFalse(controllers.isEmpty());
    for (var bean : controllers) {
      Class<?> type = Class.forName(bean.getBeanClassName());
      for (var field : type.getDeclaredFields()) {
        Class<?> dependency = field.getType();
        assertFalse(
            Db.class.isAssignableFrom(dependency)
                || JdbcOperations.class.isAssignableFrom(dependency)
                || NamedParameterJdbcOperations.class.isAssignableFrom(dependency)
                || DataSource.class.isAssignableFrom(dependency)
                || dependency.getName().startsWith("com.campuseats.mapper."),
            field + " must delegate database access to an application service");
      }
    }
  }

  @Test
  void servicesCannotDependOnHttpViews() throws ClassNotFoundException {
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(Service.class));
    var services = scanner.findCandidateComponents("com.campuseats");
    assertFalse(services.isEmpty());
    for (var bean : services) {
      Class<?> service = Class.forName(bean.getBeanClassName());
      for (var field : service.getDeclaredFields())
        assertFalse(
            field.getGenericType().getTypeName().contains("com.campuseats.web."),
            field + " cannot depend on transport views");
      for (var method : service.getDeclaredMethods())
        assertFalse(
            method.toGenericString().contains("com.campuseats.web."),
            method + " cannot depend on transport views");
    }
  }
}
