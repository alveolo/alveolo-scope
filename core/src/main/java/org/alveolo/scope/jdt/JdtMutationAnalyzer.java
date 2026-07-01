package org.alveolo.scope.jdt;

import static java.lang.Math.max;
import static java.lang.Math.min;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Annotation;
import org.eclipse.jdt.core.dom.ArrayAccess;
import org.eclipse.jdt.core.dom.ArrayCreation;
import org.eclipse.jdt.core.dom.ArrayType;
import org.eclipse.jdt.core.dom.Assignment;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CastExpression;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ConstructorInvocation;
import org.eclipse.jdt.core.dom.Dimension;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ForStatement;
import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.IExtendedModifier;
import org.eclipse.jdt.core.dom.IMethodBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;
import org.eclipse.jdt.core.dom.IVariableBinding;
import org.eclipse.jdt.core.dom.IfStatement;
import org.eclipse.jdt.core.dom.Initializer;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.Name;
import org.eclipse.jdt.core.dom.NormalAnnotation;
import org.eclipse.jdt.core.dom.NullLiteral;
import org.eclipse.jdt.core.dom.NumberLiteral;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.PostfixExpression;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleMemberAnnotation;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.StringLiteral;
import org.eclipse.jdt.core.dom.ThrowStatement;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;

/**
 * JDT-backed implementation of Alveolo Scope mutation checks.
 */
public final class JdtMutationAnalyzer {
  private static final String READONLY_ARRAY_LEVEL = "ReadonlyArrayLevel";
  private static final String FINAL_LIKE_BINDING = "FinalLikeBinding";
  private static final String FINAL_LIKE_FIELD = "FinalLikeField";
  private static final String REQUIRED_MUT_DIMENSION = "RequiredMutDimension";
  private static final String MUTABLE_ARGUMENT = "MutableArrayArgument";
  private static final String CHECKER_SUPPRESSION = "MutationChecker";
  private static final List<MethodModel> BUILT_IN_MODELS =
      List.of(
          new MethodModel("java.util.Arrays", "fill", List.of(0)),
          new MethodModel("java.util.Arrays", "sort", List.of(0)),
          new MethodModel("java.util.Arrays", "parallelSort", List.of(0)),
          new MethodModel("java.lang.System", "arraycopy", List.of(2)));

  public List<AnalysisDiagnostic> analyze(AnalysisRequest request) {
    var parsedSources = new ArrayList<ParsedSource>();
    for (AnalysisSource source : request.sources()) {
      parsedSources.add(new ParsedSource(source, parse(request, source)));
    }

    var methods = collectMethods(parsedSources);
    var diagnostics = new ArrayList<AnalysisDiagnostic>();
    var models = methodModels(request);
    for (ParsedSource parsed : parsedSources) {
      parsed.unit().accept(new MutationVisitor(
          parsed.source(), parsed.unit(), diagnostics, methods, models));
    }

    return List.copyOf(diagnostics);
  }

  private static CompilationUnit parse(AnalysisRequest request, AnalysisSource source) {
    var parser = ASTParser.newParser(AST.JLS25);
    parser.setKind(ASTParser.K_COMPILATION_UNIT);
    parser.setSource(source.source().toCharArray());
    parser.setUnitName(unitName(request, source.fileName()));
    parser.setResolveBindings(true);
    parser.setBindingsRecovery(true);
    parser.setStatementsRecovery(true);
    parser.setEnvironment(
        pathEntries(request.classpath(), request.modulePath()),
        pathEntries(request.sourcePath()),
        null,
        true);
    parser.setCompilerOptions(compilerOptions(request.sourceLevel()));
    return (CompilationUnit) parser.createAST(null);
  }

  private static Map<String, String> compilerOptions(String sourceLevel) {
    var options = JavaCore.getOptions();
    JavaCore.setComplianceOptions(sourceLevel, options);
    return options;
  }

  private static String[] pathEntries(List<Path> first) {
    return first.stream()
        .map(path -> path.toAbsolutePath().normalize())
        .filter(Files::exists)
        .map(Path::toString)
        .toArray(String[]::new);
  }

  private static String[] pathEntries(List<Path> first, List<Path> second) {
    var entries = new ArrayList<String>(first.size() + second.size());
    first.stream()
        .map(path -> path.toAbsolutePath().normalize())
        .filter(Files::exists)
        .map(Path::toString)
        .forEach(entries::add);
    second.stream()
        .map(path -> path.toAbsolutePath().normalize())
        .filter(Files::exists)
        .map(Path::toString)
        .forEach(entries::add);
    return entries.toArray(String[]::new);
  }

  private static String unitName(AnalysisRequest request, String fileName) {
    Path sourceFile = Path.of(fileName).toAbsolutePath().normalize();
    for (Path rawRoot : request.sourcePath()) {
      Path root = rawRoot.toAbsolutePath().normalize();
      if (sourceFile.startsWith(root))
        return root.relativize(sourceFile).toString().replace(File.separatorChar, '/');
    }

    return fileName.replace(File.separatorChar, '/');
  }

  private static MethodIndex collectMethods(List<ParsedSource> parsedSources) {
    var byKey = new HashMap<String, MethodInfo>();
    var byName = new HashMap<String, List<MethodInfo>>();
    for (ParsedSource parsed : parsedSources) {
      parsed.unit().accept(new ASTVisitor() {
        @Override
        public boolean visit(MethodDeclaration node) {
          var method = MethodInfo.from(node);
          String key = method.key();
          if (key != null)
            byKey.put(key, method);

          byName.computeIfAbsent(method.name(), ignored -> new ArrayList<>()).add(method);
          return false;
        }
      });
    }

    return new MethodIndex(byKey, byName);
  }

  private static List<MethodModel> methodModels(AnalysisRequest request) {
    if (request.modelFiles().isEmpty())
      return BUILT_IN_MODELS;

    var models = new ArrayList<>(BUILT_IN_MODELS);
    for (Path modelFile : request.modelFiles()) {
      try {
        for (String line : Files.readAllLines(modelFile)) {
          parseModelLine(line).ifPresent(models::add);
        }
      } catch (IOException exception) {
        throw new IllegalStateException(
            "Unable to read Alveolo Scope model file " + modelFile, exception);
      }
    }

    return List.copyOf(models);
  }

  private static Optional<MethodModel> parseModelLine(String rawLine) {
    String line = rawLine.trim();
    if (line.isEmpty() || line.startsWith("#"))
      return Optional.empty();

    int mutableArgIndex = line.indexOf("mutableArg=");
    if (mutableArgIndex < 0)
      throw new IllegalArgumentException("Model line must contain mutableArg=: " + rawLine);

    String methodPattern = line.substring(0, mutableArgIndex).trim();
    if (methodPattern.endsWith(":"))
      methodPattern = methodPattern.substring(0, methodPattern.length() - 1).trim();

    int ownerSeparator = methodPattern.indexOf('#');
    if (ownerSeparator < 1)
      throw new IllegalArgumentException("Model line must contain owner#method: " + rawLine);

    String owner = methodPattern.substring(0, ownerSeparator).trim();
    String methodAndParameters = methodPattern.substring(ownerSeparator + 1).trim();
    int parameterStart = methodAndParameters.indexOf('(');
    String methodName = parameterStart >= 0
        ? methodAndParameters.substring(0, parameterStart)
        : methodAndParameters;

    var mutableArgIndexes = new ArrayList<Integer>();
    String mutableArgs = line.substring(mutableArgIndex + "mutableArg=".length()).trim();
    for (String mutableArg : mutableArgs.split(",")) {
      String trimmed = mutableArg.trim();
      if (!trimmed.isEmpty())
        mutableArgIndexes.add(Integer.parseInt(trimmed));
    }

    if (owner.isEmpty() || methodName.isEmpty() || mutableArgIndexes.isEmpty())
      throw new IllegalArgumentException("Invalid model line: " + rawLine);

    return Optional.of(new MethodModel(owner, methodName, List.copyOf(mutableArgIndexes)));
  }

  private static final class MutationVisitor extends ASTVisitor {
    private final AnalysisSource source;
    private final CompilationUnit unit;
    private final List<AnalysisDiagnostic> diagnostics;
    private final MethodIndex methods;
    private final List<MethodModel> models;
    private final ArrayDeque<Map<String, VarInfo>> scopes = new ArrayDeque<>();
    private final Map<String, VarInfo> variablesByKey = new HashMap<>();
    private final Map<IVariableBinding, VarInfo> variablesByBinding = new IdentityHashMap<>();

    MutationVisitor(
        AnalysisSource source,
        CompilationUnit unit,
        List<AnalysisDiagnostic> diagnostics,
        MethodIndex methods,
        List<MethodModel> models) {
      this.source = source;
      this.unit = unit;
      this.diagnostics = diagnostics;
      this.methods = methods;
      this.models = models;
      scopes.push(new HashMap<>());
    }

    @Override
    public boolean visit(TypeDeclaration node) {
      predeclareFields(node);
      new FieldInitializationAnalyzer(node, this).analyze();
      return true;
    }

    @Override
    public boolean visit(FieldDeclaration node) {
      return false;
    }

    @Override
    public boolean visit(MethodDeclaration node) {
      scopes.push(new HashMap<>());
      for (Object parameter : node.parameters()) {
        if (parameter instanceof SingleVariableDeclaration declaration) {
          declareParameter(declaration);
        }
      }

      return true;
    }

    @Override
    public void endVisit(MethodDeclaration node) {
      scopes.pop();
    }

    @Override
    public boolean visit(Block node) {
      if (!(node.getParent() instanceof MethodDeclaration)
          && !(node.getParent() instanceof Initializer))
        scopes.push(new HashMap<>());

      return true;
    }

    @Override
    public void endVisit(Block node) {
      if (!(node.getParent() instanceof MethodDeclaration)
          && !(node.getParent() instanceof Initializer))
        scopes.pop();
    }

    @Override
    public boolean visit(VariableDeclarationStatement node) {
      declareFragments(node.getType(), node.fragments(), node.modifiers(), false);
      return true;
    }

    @Override
    public boolean visit(VariableDeclarationExpression node) {
      declareFragments(node.getType(), node.fragments(), node.modifiers(), false);
      return true;
    }

    @Override
    public boolean visit(IfStatement node) {
      node.getExpression().accept(this);

      var before = initializedSnapshot();
      restoreInitialized(before);
      node.getThenStatement().accept(this);
      var thenState = initializedSnapshot();

      restoreInitialized(before);
      if (node.getElseStatement() != null)
        node.getElseStatement().accept(this);
      var elseState = initializedSnapshot();

      mergeInitialized(before, thenState, elseState);
      return false;
    }

    @Override
    public boolean visit(Assignment node) {
      checkMutatingTarget(node.getLeftHandSide(), node.getRightHandSide(), node, true);
      return true;
    }

    @Override
    public boolean visit(PrefixExpression node) {
      if (isMutationOperator(node.getOperator()))
        checkMutatingTarget(node.getOperand(), null, node, false);

      return true;
    }

    @Override
    public boolean visit(PostfixExpression node) {
      checkMutatingTarget(node.getOperand(), null, node, false);
      return true;
    }

    @Override
    public boolean visit(MethodInvocation node) {
      checkExecutableBoundary(node, node.arguments(), methodInfo(node));
      checkModeledArguments(node);
      return true;
    }

    @Override
    public boolean visit(ClassInstanceCreation node) {
      checkExecutableBoundary(node, node.arguments(), methodInfo(node));
      return true;
    }

    private void predeclareFields(TypeDeclaration type) {
      for (FieldDeclaration field : type.getFields()) {
        declareFragments(field.getType(), field.fragments(), field.modifiers(), true);
      }
    }

    private void declareParameter(SingleVariableDeclaration declaration) {
      var binding = declaration.resolveBinding();
      var info = new VarInfo(
          key(binding),
          declaration.getName().getIdentifier(),
          mutabilityForParameter(declaration),
          hasMutAnnotation(declaration.modifiers()),
          false,
          true,
          hasModifier(declaration.modifiers(), Modifier.ModifierKeyword.FINAL_KEYWORD),
          effectivelyFinal(binding),
          true,
          declaration);
      put(info, binding);
    }

    private void declareFragments(
        Type type, List<?> fragments, List<?> modifiers, boolean field) {
      for (Object item : fragments) {
        if (!(item instanceof VariableDeclarationFragment fragment))
          continue;

        var binding = fragment.resolveBinding();
        boolean javaFinal = hasModifier(modifiers, Modifier.ModifierKeyword.FINAL_KEYWORD);
        boolean initialized = field || fragment.getInitializer() != null;
        var mutability = mutabilityForDeclaration(
            type, fragment.extraDimensions(), fragment.getInitializer());
        var info = new VarInfo(
            key(binding),
            fragment.getName().getIdentifier(),
            mutability,
            hasMutAnnotation(modifiers),
            field,
            false,
            javaFinal,
            effectivelyFinal(binding),
            initialized,
            fragment);
        put(info, binding);

        if (fragment.getInitializer() != null)
          checkArrayAssignmentCompatibility(
              mutability, fragment.getInitializer(), fragment);
      }
    }

    private void put(VarInfo info, IVariableBinding binding) {
      scopes.peek().put(info.name(), info);
      if (info.key() != null)
        variablesByKey.put(info.key(), info);
      if (binding != null)
        variablesByBinding.put(binding.getVariableDeclaration(), info);
    }

    private Map<VarInfo, Boolean> initializedSnapshot() {
      var snapshot = new IdentityHashMap<VarInfo, Boolean>();
      for (Map<String, VarInfo> scope : scopes) {
        for (VarInfo info : scope.values()) {
          snapshot.put(info, info.initialized());
        }
      }
      for (VarInfo info : variablesByKey.values()) {
        snapshot.put(info, info.initialized());
      }
      return snapshot;
    }

    private static void restoreInitialized(Map<VarInfo, Boolean> snapshot) {
      for (var entry : snapshot.entrySet()) {
        entry.getKey().setInitialized(entry.getValue());
      }
    }

    private static void mergeInitialized(
        Map<VarInfo, Boolean> before,
        Map<VarInfo, Boolean> thenState,
        Map<VarInfo, Boolean> elseState) {
      var mergedKeys = new IdentityHashMap<VarInfo, Boolean>();
      mergedKeys.putAll(before);
      mergedKeys.putAll(thenState);
      mergedKeys.putAll(elseState);
      for (VarInfo info : mergedKeys.keySet()) {
        boolean initialized = before.getOrDefault(info, false)
            || thenState.getOrDefault(info, false)
            || elseState.getOrDefault(info, false);
        info.setInitialized(initialized);
      }
    }

    private void checkMutatingTarget(
        Expression target,
        Expression assignedValue,
        ASTNode diagnosticNode,
        boolean allowSingleInitialization) {
      var strippedTarget = unparenthesized(target);
      if (strippedTarget instanceof ArrayAccess access) {
        checkArrayWrite(access, diagnosticNode);
        return;
      }

      checkBindingWrite(strippedTarget, assignedValue, diagnosticNode, allowSingleInitialization);
    }

    private void checkArrayWrite(ArrayAccess access, ASTNode diagnosticNode) {
      if (expressionArrayMutability(access.getArray()).allows(0))
        return;

      report(
          READONLY_ARRAY_LEVEL,
          "Readonly array level may not be written; add @Mut to that array dimension",
          diagnosticNode);
    }

    private void checkBindingWrite(
        Expression target,
        Expression assignedValue,
        ASTNode diagnosticNode,
        boolean allowSingleInitialization) {
      var info = variableInfo(target);
      if (info == null)
        return;

      if (info.field()) {
        if (!info.javaFinal() && !info.bindingMutable() && !isFieldInitializationContext(target))
          report(FINAL_LIKE_FIELD, "Field is final-like by default; add @Mut", diagnosticNode);

        checkArrayAssignmentCompatibility(info.arrayMutability(), assignedValue, diagnosticNode);
        return;
      }

      if (info.javaFinal() || info.bindingMutable() || isLoopDeclaredForLoopUpdate(info, target)) {
        checkArrayAssignmentCompatibility(info.arrayMutability(), assignedValue, diagnosticNode);
        return;
      }

      if (!info.effectivelyFinal()) {
        report(FINAL_LIKE_BINDING, "Binding is final-like by default; add @Mut", diagnosticNode);
        return;
      }

      if (allowSingleInitialization && !info.initialized()) {
        info.setInitialized(true);
        checkArrayAssignmentCompatibility(info.arrayMutability(), assignedValue, diagnosticNode);
        return;
      }

      report(FINAL_LIKE_BINDING, "Binding is final-like by default; add @Mut", diagnosticNode);
    }

    private boolean isLoopDeclaredForLoopUpdate(VarInfo info, ASTNode target) {
      ASTNode current = target;
      while (current != null) {
        ASTNode parent = current.getParent();
        if (parent instanceof ForStatement forStatement
            && forStatement.updaters().contains(current))
          return isDeclaredInForInitializer(info, forStatement);

        if (current instanceof ExpressionStatement
            && parent instanceof ForStatement forStatement
            && forStatement.updaters().contains(current))
          return isDeclaredInForInitializer(info, forStatement);

        current = parent;
      }

      return false;
    }

    private boolean isDeclaredInForInitializer(VarInfo info, ForStatement forStatement) {
      for (Object initializer : forStatement.initializers()) {
        if (!(initializer instanceof VariableDeclarationExpression declaration))
          continue;

        for (Object fragmentItem : declaration.fragments()) {
          if (fragmentItem instanceof VariableDeclarationFragment fragment) {
            var fragmentInfo = variableInfo(fragment.getName());
            if (fragmentInfo == info)
              return true;
          }
        }
      }

      return false;
    }

    private boolean isFieldInitializationContext(ASTNode node) {
      ASTNode current = node;
      while (current != null) {
        if (current instanceof MethodDeclaration method)
          return method.isConstructor();

        if (current instanceof Initializer)
          return true;

        if (current instanceof TypeDeclaration)
          return false;

        current = current.getParent();
      }

      return false;
    }

    private void checkArrayAssignmentCompatibility(
        ArrayMutability targetMutability,
        Expression assignedValue,
        ASTNode diagnosticNode) {
      if (assignedValue == null
          || unparenthesized(assignedValue) instanceof NullLiteral
          || targetMutability.isEmpty())
        return;

      var assignedMutability = expressionArrayMutability(assignedValue);
      for (int dimension : targetMutability.mutableDimensions()) {
        if (!assignedMutability.allows(dimension)) {
          report(
              REQUIRED_MUT_DIMENSION,
              "Assigned array expression does not provide required @Mut dimension",
              diagnosticNode);
          return;
        }
      }
    }

    private void checkExecutableBoundary(
        ASTNode node, List<?> arguments, MethodInfo method) {
      if (method == null)
        return;

      int checkedArgumentCount = min(method.parameters().size(), arguments.size());
      for (int index = 0; index < checkedArgumentCount; index++) {
        var requiredDimensions = method.parameters().get(index).mutableDimensions();
        if (requiredDimensions.isEmpty())
          continue;

        if (method.varargs() && index == method.parameters().size() - 1) {
          if (!varargsArgumentSatisfies(requiredDimensions, arguments, index))
            reportMutableArgument(node, index);
          continue;
        }

        if (!argumentSatisfies((Expression) arguments.get(index), requiredDimensions))
          reportMutableArgument(node, index);
      }
    }

    private boolean varargsArgumentSatisfies(
        List<Integer> requiredDimensions, List<?> arguments, int parameterIndex) {
      if (arguments.size() != parameterIndex + 1)
        return true;

      var argument = (Expression) arguments.get(parameterIndex);
      var type = argument.resolveTypeBinding();
      if (type == null || !type.isArray())
        return true;

      return argumentSatisfies(argument, requiredDimensions);
    }

    private void checkModeledArguments(MethodInvocation node) {
      var methodRef = methodRef(node);
      if (methodRef == null)
        return;

      for (MethodModel model : models) {
        if (!model.matches(methodRef))
          continue;

        for (int index : model.mutableArgIndexes()) {
          if (index < node.arguments().size()
              && !argumentSatisfies((Expression) node.arguments().get(index), List.of(0))) {
            reportMutableArgument(node, index);
            return;
          }
        }
      }
    }

    private boolean argumentSatisfies(Expression argument, List<Integer> requiredDimensions) {
      if (unparenthesized(argument) instanceof NullLiteral)
        return true;

      var mutability = expressionArrayMutability(argument);
      for (int dimension : requiredDimensions) {
        if (!mutability.allows(dimension))
          return false;
      }

      return true;
    }

    private void reportMutableArgument(ASTNode node, int argumentIndex) {
      report(
          MUTABLE_ARGUMENT,
          "Argument " + argumentIndex
              + " is passed to a mutable array parameter; pass a mutable array reference",
          node);
    }

    private ArrayMutability mutabilityForDeclaration(
        Type type, List<?> extraDimensions, Expression initializer) {
      if (type.isVar())
        return initializer == null
            ? ArrayMutability.empty()
            : expressionArrayMutability(initializer);

      return ArrayMutability.fromType(type).appendDimensions(extraDimensions);
    }

    private MethodInfo methodInfo(MethodInvocation node) {
      var binding = node.resolveMethodBinding();
      var fromBinding = methods.lookup(binding);
      if (fromBinding != null)
        return fromBinding;

      if (binding != null)
        return MethodInfo.from(binding);

      return methods.lookupByName(node.getName().getIdentifier(), node.arguments().size());
    }

    private MethodInfo methodInfo(ClassInstanceCreation node) {
      var binding = node.resolveConstructorBinding();
      var fromBinding = methods.lookup(binding);
      return fromBinding != null ? fromBinding : MethodInfo.from(binding);
    }

    private MethodRef methodRef(MethodInvocation node) {
      var binding = node.resolveMethodBinding();
      if (binding != null) {
        var declaringClass = binding.getDeclaringClass();
        if (declaringClass != null)
          return new MethodRef(declaringClass.getQualifiedName(), binding.getName());
      }

      var expression = node.getExpression();
      if (expression instanceof Name name) {
        String owner = switch (name.getFullyQualifiedName()) {
          case "Arrays" -> "java.util.Arrays";
          case "System" -> "java.lang.System";
          default -> resolvedOwnerName(name.getFullyQualifiedName());
        };
        return new MethodRef(owner, node.getName().getIdentifier());
      }

      return null;
    }

    private String resolvedOwnerName(String owner) {
      if (owner.indexOf('.') >= 0)
        return owner;

      var packageDeclaration = unit.getPackage();
      if (packageDeclaration == null)
        return owner;

      return packageDeclaration.getName().getFullyQualifiedName() + "." + owner;
    }

    private ArrayMutability expressionArrayMutability(Expression expression) {
      var indexed = indexedRoot(expression);
      return rootArrayMutability(indexed.root()).shift(indexed.depth());
    }

    private ArrayMutability rootArrayMutability(Expression expression) {
      var stripped = unparenthesized(expression);
      if (stripped instanceof ArrayCreation creation)
        return ArrayMutability.fromArrayCreation(creation);

      if (stripped instanceof CastExpression cast)
        return ArrayMutability.fromType(cast.getType());

      if (stripped instanceof MethodInvocation invocation) {
        var method = methodInfo(invocation);
        if (method != null)
          return method.returnMutability();
      }

      var info = variableInfo(stripped);
      if (info != null)
        return info.arrayMutability();

      var type = stripped.resolveTypeBinding();
      return ArrayMutability.fromTypeBinding(type);
    }

    private VarInfo variableInfo(Expression expression) {
      var binding = variableBinding(expression);
      if (binding != null) {
        var declaration = binding.getVariableDeclaration();
        var direct = variablesByBinding.get(declaration);
        if (direct != null)
          return direct;

        var byKey = variablesByKey.get(key(declaration));
        if (byKey != null)
          return byKey;

        return new VarInfo(
            key(declaration),
            declaration.getName(),
            ArrayMutability.fromTypeBinding(declaration.getType()),
            hasMutAnnotation(declaration.getAnnotations()),
            declaration.isField(),
            declaration.isParameter(),
            Modifier.isFinal(declaration.getModifiers()),
            declaration.isEffectivelyFinal(),
            true,
            expression);
      }

      if (expression instanceof SimpleName name) {
        for (Map<String, VarInfo> scope : scopes) {
          var info = scope.get(name.getIdentifier());
          if (info != null)
            return info;
        }
      }

      return null;
    }

    private IVariableBinding variableBinding(Expression expression) {
      if (expression instanceof SimpleName name) {
        var binding = name.resolveBinding();
        return binding instanceof IVariableBinding variable ? variable : null;
      }

      if (expression instanceof FieldAccess fieldAccess)
        return fieldAccess.resolveFieldBinding();

      if (expression instanceof QualifiedName qualifiedName) {
        var binding = qualifiedName.resolveBinding();
        return binding instanceof IVariableBinding variable ? variable : null;
      }

      return null;
    }

    private void report(String code, String message, ASTNode node) {
      if (isSuppressed(node))
        return;

      int start = max(0, node.getStartPosition());
      int line = unit.getLineNumber(start);
      int column = unit.getColumnNumber(start) + 1;
      diagnostics.add(new AnalysisDiagnostic(
          code,
          message,
          source.fileName(),
          start,
          max(1, node.getLength()),
          line,
          column));
    }

    private boolean isSuppressed(ASTNode node) {
      ASTNode current = node;
      while (current != null) {
        if (current instanceof VariableDeclarationStatement declaration
            && suppressesMutationChecker(declaration.modifiers()))
          return true;

        if (current instanceof VariableDeclarationExpression declaration
            && suppressesMutationChecker(declaration.modifiers()))
          return true;

        if (current instanceof FieldDeclaration declaration
            && suppressesMutationChecker(declaration.modifiers()))
          return true;

        if (current instanceof SingleVariableDeclaration declaration
            && suppressesMutationChecker(declaration.modifiers()))
          return true;

        if (current instanceof MethodDeclaration declaration
            && suppressesMutationChecker(declaration.modifiers()))
          return true;

        if (current instanceof TypeDeclaration declaration
            && suppressesMutationChecker(declaration.modifiers()))
          return true;

        current = current.getParent();
      }

      return false;
    }
  }

  private static final class FieldInitializationAnalyzer {
    private final TypeDeclaration type;
    private final MutationVisitor visitor;
    private final Map<String, FieldInfo> fields = new LinkedHashMap<>();
    private final Set<String> reportedMissing = new HashSet<>();

    FieldInitializationAnalyzer(TypeDeclaration type, MutationVisitor visitor) {
      this.type = type;
      this.visitor = visitor;
    }

    void analyze() {
      collectTrackedFields();
      if (fields.isEmpty())
        return;

      var staticState = initializationState(true);
      requireAssigned(staticState, true);

      var instanceState = initializationState(false);
      var constructors = constructors();
      if (constructors.isEmpty()) {
        requireAssigned(instanceState, false);
        return;
      }

      for (MethodDeclaration constructor : constructors) {
        var constructorState = analyzeBlock(
            constructor.getBody(), instanceState.copy(), false, false);
        if (constructorState.completesNormally())
          requireAssigned(constructorState, false);
      }
    }

    private void collectTrackedFields() {
      for (FieldDeclaration declaration : type.getFields()) {
        boolean isStatic = hasModifier(declaration.modifiers(), Modifier.ModifierKeyword.STATIC_KEYWORD);
        boolean javaFinal = hasModifier(declaration.modifiers(), Modifier.ModifierKeyword.FINAL_KEYWORD);
        boolean suppressed = suppressesMutationChecker(declaration.modifiers());
        boolean mutable = hasMutAnnotation(declaration.modifiers());
        if (javaFinal || suppressed || mutable)
          continue;

        for (Object item : declaration.fragments()) {
          if (item instanceof VariableDeclarationFragment fragment) {
            var binding = fragment.resolveBinding();
            fields.put(fieldKey(binding, fragment.getName().getIdentifier()),
                new FieldInfo(fragment, isStatic));
          }
        }
      }
    }

    private List<MethodDeclaration> constructors() {
      var constructors = new ArrayList<MethodDeclaration>();
      for (MethodDeclaration method : type.getMethods()) {
        if (method.isConstructor() && method.getBody() != null)
          constructors.add(method);
      }

      return List.copyOf(constructors);
    }

    private InitState initializationState(boolean staticPhase) {
      var state = startState(staticPhase);
      for (Object bodyDeclaration : type.bodyDeclarations()) {
        if (bodyDeclaration instanceof FieldDeclaration declaration) {
          boolean declarationStatic =
              hasModifier(declaration.modifiers(), Modifier.ModifierKeyword.STATIC_KEYWORD);
          if (declarationStatic != staticPhase)
            continue;

          for (Object item : declaration.fragments()) {
            if (item instanceof VariableDeclarationFragment fragment
                && fragment.getInitializer() != null) {
              String key = fieldKey(fragment.resolveBinding(), fragment.getName().getIdentifier());
              if (fields.containsKey(key))
                state = state.assign(key, fragment);
            }
          }
        } else if (bodyDeclaration instanceof Initializer initializer
            && Modifier.isStatic(initializer.getModifiers()) == staticPhase) {
          state = analyzeBlock(initializer.getBody(), state, staticPhase, true);
        }
      }

      return state;
    }

    private InitState startState(boolean staticPhase) {
      var unassigned = new HashSet<String>();
      for (var entry : fields.entrySet()) {
        if (entry.getValue().isStatic() == staticPhase)
          unassigned.add(entry.getKey());
      }

      return new InitState(new HashSet<>(), unassigned, true);
    }

    private InitState analyzeBlock(
        Block block, InitState inputState, boolean staticPhase, boolean initializerBlock) {
      if (block == null)
        return inputState;

      var current = inputState.copy();
      boolean firstStatement = true;
      for (Object item : block.statements()) {
        if (!current.completesNormally())
          return current;

        var statement = (Statement) item;
        if (firstStatement
            && !staticPhase
            && !initializerBlock
            && statement instanceof ConstructorInvocation) {
          current = current.withAllPhaseFields(false);
          firstStatement = false;
          continue;
        }

        current = analyzeStatement(statement, current, staticPhase, initializerBlock);
        firstStatement = false;
      }

      return current;
    }

    private InitState analyzeStatement(
        Statement statement, InitState inputState, boolean staticPhase, boolean initializerBlock) {
      if (statement instanceof Block block)
        return analyzeBlock(block, inputState, staticPhase, initializerBlock);

      if (statement instanceof ExpressionStatement expressionStatement)
        return analyzeExpression(expressionStatement.getExpression(), inputState, staticPhase);

      if (statement instanceof IfStatement ifStatement)
        return analyzeIf(ifStatement, inputState, staticPhase, initializerBlock);

      if (statement instanceof ReturnStatement) {
        if (!initializerBlock)
          requireAssigned(inputState, staticPhase);
        return inputState.withoutNormalCompletion();
      }

      if (statement instanceof ThrowStatement)
        return inputState.withoutNormalCompletion();

      return inputState;
    }

    private InitState analyzeExpression(
        Expression expression, InitState inputState, boolean staticPhase) {
      var stripped = unparenthesized(expression);
      if (stripped instanceof Assignment assignment) {
        var afterExpression =
            analyzeExpression(assignment.getRightHandSide(), inputState, staticPhase);
        return analyzeFieldAssignment(assignment.getLeftHandSide(), assignment, afterExpression, staticPhase);
      }

      return inputState;
    }

    private InitState analyzeIf(
        IfStatement ifStatement,
        InitState inputState,
        boolean staticPhase,
        boolean initializerBlock) {
      var thenState =
          analyzeStatement(ifStatement.getThenStatement(), inputState.copy(), staticPhase, initializerBlock);
      var elseState = ifStatement.getElseStatement() == null
          ? inputState.copy()
          : analyzeStatement(ifStatement.getElseStatement(), inputState.copy(), staticPhase, initializerBlock);
      return thenState.merge(elseState);
    }

    private InitState analyzeFieldAssignment(
        Expression target, ASTNode diagnosticNode, InitState state, boolean staticPhase) {
      var binding = visitor.variableBinding(unparenthesized(target));
      String key = fieldKey(binding, target.toString());
      var field = fields.get(key);
      if (field == null || field.isStatic() != staticPhase)
        return state;

      return state.assign(key, diagnosticNode);
    }

    private void requireAssigned(InitState state, boolean staticPhase) {
      for (var entry : fields.entrySet()) {
        var key = entry.getKey();
        var info = entry.getValue();
        if (info.isStatic() != staticPhase || state.assigned().contains(key))
          continue;

        if (!reportedMissing.add(key + ":" + staticPhase))
          continue;

        visitor.report(
            FINAL_LIKE_FIELD,
            "Field is final-like by default and must be assigned on every initialization path; add @Mut",
            info.fragment());
      }
    }

    private final class InitState {
      private final Set<String> assigned;
      private final Set<String> unassigned;
      private final boolean completesNormally;

      InitState(Set<String> assigned, Set<String> unassigned, boolean completesNormally) {
        this.assigned = assigned;
        this.unassigned = unassigned;
        this.completesNormally = completesNormally;
      }

      InitState copy() {
        return new InitState(new HashSet<>(assigned), new HashSet<>(unassigned), completesNormally);
      }

      InitState assign(String key, ASTNode diagnosticNode) {
        var copy = copy();
        if (!copy.unassigned.remove(key)) {
          visitor.report(
              FINAL_LIKE_FIELD,
              "Field is final-like by default and may only be assigned once; add @Mut",
              diagnosticNode);
        }
        copy.assigned.add(key);
        return copy;
      }

      InitState withoutNormalCompletion() {
        return new InitState(new HashSet<>(assigned), new HashSet<>(unassigned), false);
      }

      InitState withAllPhaseFields(boolean staticPhase) {
        var copy = copy();
        for (var entry : fields.entrySet()) {
          if (entry.getValue().isStatic() != staticPhase)
            continue;

          copy.assigned.add(entry.getKey());
          copy.unassigned.remove(entry.getKey());
        }

        return copy;
      }

      InitState merge(InitState other) {
        if (!completesNormally)
          return other.copy();

        if (!other.completesNormally)
          return copy();

        var mergedAssigned = new HashSet<>(assigned);
        mergedAssigned.retainAll(other.assigned);

        var mergedUnassigned = new HashSet<>(unassigned);
        mergedUnassigned.retainAll(other.unassigned);

        return new InitState(mergedAssigned, mergedUnassigned, true);
      }

      Set<String> assigned() {
        return assigned;
      }

      boolean completesNormally() {
        return completesNormally;
      }
    }
  }

  private record ParsedSource(AnalysisSource source, CompilationUnit unit) {}

  private record MethodIndex(
      Map<String, MethodInfo> byKey, Map<String, List<MethodInfo>> byName) {
    MethodInfo lookup(IMethodBinding binding) {
      if (binding == null)
        return null;

      var method = byKey.get(key(binding.getMethodDeclaration()));
      return method != null ? method : byKey.get(key(binding));
    }

    MethodInfo lookupByName(String name, int argumentCount) {
      var methods = byName.get(name);
      if (methods == null)
        return null;

      MethodInfo fallback = null;
      for (MethodInfo method : methods) {
        if (method.parameters().size() == argumentCount)
          return method;
        fallback = method;
      }

      return fallback;
    }
  }

  private record MethodInfo(
      String key,
      String name,
      ArrayMutability returnMutability,
      List<ArrayMutability> parameters,
      boolean varargs) {
    static MethodInfo from(MethodDeclaration declaration) {
      var binding = declaration.resolveBinding();
      var parameters = new ArrayList<ArrayMutability>();
      for (Object item : declaration.parameters()) {
        parameters.add(mutabilityForParameter((SingleVariableDeclaration) item));
      }

      var returnMutability = declaration.isConstructor() || declaration.getReturnType2() == null
          ? ArrayMutability.empty()
          : ArrayMutability.fromType(declaration.getReturnType2());
      String name = declaration.isConstructor() ? "<init>" : declaration.getName().getIdentifier();
      return new MethodInfo(
          JdtMutationAnalyzer.key(binding),
          name,
          returnMutability,
          List.copyOf(parameters),
          hasVarargs(declaration));
    }

    static MethodInfo from(IMethodBinding binding) {
      if (binding == null)
        return null;

      var parameters = new ArrayList<ArrayMutability>();
      for (ITypeBinding parameterType : binding.getParameterTypes()) {
        parameters.add(ArrayMutability.fromTypeBinding(parameterType));
      }

      return new MethodInfo(
          JdtMutationAnalyzer.key(binding.getMethodDeclaration()),
          binding.isConstructor() ? "<init>" : binding.getName(),
          ArrayMutability.fromTypeBinding(binding.getReturnType()),
          List.copyOf(parameters),
          binding.isVarargs());
    }

    private static boolean hasVarargs(MethodDeclaration declaration) {
      for (Object item : declaration.parameters()) {
        if (item instanceof SingleVariableDeclaration parameter && parameter.isVarargs())
          return true;
      }
      return false;
    }
  }

  private record VarInfo(
      String key,
      String name,
      ArrayMutability arrayMutability,
      boolean bindingMutable,
      boolean field,
      boolean parameter,
      boolean javaFinal,
      boolean effectivelyFinal,
      ASTNode declaration) {
    private static final Map<VarInfo, Boolean> INITIALIZED = new IdentityHashMap<>();

    VarInfo(
        String key,
        String name,
        ArrayMutability arrayMutability,
        boolean bindingMutable,
        boolean field,
        boolean parameter,
        boolean javaFinal,
        boolean effectivelyFinal,
        boolean initialized,
        ASTNode declaration) {
      this(
          key,
          name,
          arrayMutability,
          bindingMutable,
          field,
          parameter,
          javaFinal,
          effectivelyFinal,
          declaration);
      INITIALIZED.put(this, initialized);
    }

    boolean initialized() {
      return INITIALIZED.getOrDefault(this, true);
    }

    void setInitialized(boolean initialized) {
      INITIALIZED.put(this, initialized);
    }
  }

  private record FieldInfo(VariableDeclarationFragment fragment, boolean isStatic) {}

  private record IndexedRoot(Expression root, int depth) {}

  private record MethodRef(String owner, String methodName) {}

  private record MethodModel(String owner, String methodName, List<Integer> mutableArgIndexes) {
    boolean matches(MethodRef methodRef) {
      return owner.equals(methodRef.owner()) && methodName.equals(methodRef.methodName());
    }
  }

  private record ArrayMutability(List<Boolean> dimensions) {
    static ArrayMutability empty() {
      return new ArrayMutability(List.of());
    }

    static ArrayMutability fromType(Type type) {
      if (!(type instanceof ArrayType arrayType))
        return empty();

      var dimensions = new ArrayList<Boolean>();
      for (Object item : arrayType.dimensions()) {
        dimensions.add(item instanceof Dimension dimension
            && hasMutAnnotation(dimension.annotations()));
      }

      return new ArrayMutability(List.copyOf(dimensions));
    }

    static ArrayMutability fromTypeBinding(ITypeBinding type) {
      if (type == null || !type.isArray())
        return empty();

      var dimensions = new ArrayList<Boolean>();
      ITypeBinding current = type;
      while (current != null && current.isArray()) {
        dimensions.add(hasMutAnnotation(current.getTypeAnnotations()));
        current = current.getComponentType();
      }

      return new ArrayMutability(List.copyOf(dimensions));
    }

    static ArrayMutability fromArrayCreation(ArrayCreation creation) {
      int dimensionCount = creation.getType().getDimensions();
      int allocatedDimensionCount =
          creation.getInitializer() == null ? creation.dimensions().size() : 0;
      var dimensions = new ArrayList<Boolean>(dimensionCount);
      for (int index = 0; index < dimensionCount; index++) {
        dimensions.add(index < allocatedDimensionCount);
      }

      return new ArrayMutability(List.copyOf(dimensions));
    }

    ArrayMutability appendDimensions(List<?> extraDimensions) {
      if (extraDimensions.isEmpty())
        return this;

      var appended = new ArrayList<>(dimensions);
      for (Object item : extraDimensions) {
        if (item instanceof SyntheticDimension dimension) {
          appended.add(dimension.mutable());
        } else {
          appended.add(item instanceof Dimension dimension
              && hasMutAnnotation(dimension.annotations()));
        }
      }

      return new ArrayMutability(List.copyOf(appended));
    }

    ArrayMutability shift(int depth) {
      if (depth <= 0)
        return this;

      if (depth >= dimensions.size())
        return empty();

      return new ArrayMutability(List.copyOf(dimensions.subList(depth, dimensions.size())));
    }

    boolean allows(int dimension) {
      return dimension >= 0
          && dimension < dimensions.size()
          && dimensions.get(dimension);
    }

    boolean isEmpty() {
      for (boolean dimension : dimensions) {
        if (dimension)
          return false;
      }
      return true;
    }

    List<Integer> mutableDimensions() {
      var mutableDimensions = new ArrayList<Integer>();
      for (int index = 0; index < dimensions.size(); index++) {
        if (dimensions.get(index))
          mutableDimensions.add(index);
      }
      return List.copyOf(mutableDimensions);
    }
  }

  private static ArrayMutability mutabilityForParameter(SingleVariableDeclaration declaration) {
    var mutability = ArrayMutability.fromType(declaration.getType())
        .appendDimensions(declaration.extraDimensions());
    if (declaration.isVarargs())
      mutability = mutability.appendDimensions(List.of(new SyntheticDimension(
          hasMutAnnotation(declaration.varargsAnnotations()))));

    return mutability;
  }

  private static IndexedRoot indexedRoot(Expression expression) {
    var current = unparenthesized(expression);
    int depth = 0;
    while (current instanceof ArrayAccess access) {
      depth++;
      current = unparenthesized(access.getArray());
    }

    return new IndexedRoot(current, depth);
  }

  private static Expression unparenthesized(Expression expression) {
    while (expression instanceof ParenthesizedExpression parenthesized) {
      expression = parenthesized.getExpression();
    }

    return expression;
  }

  private static boolean isMutationOperator(PrefixExpression.Operator operator) {
    return operator == PrefixExpression.Operator.INCREMENT
        || operator == PrefixExpression.Operator.DECREMENT;
  }

  private static boolean hasModifier(List<?> modifiers, Modifier.ModifierKeyword keyword) {
    for (Object modifier : modifiers) {
      if (modifier instanceof Modifier typedModifier
          && typedModifier.getKeyword() == keyword)
        return true;
    }

    return false;
  }

  private static boolean hasMutAnnotation(List<?> annotations) {
    for (Object item : annotations) {
      if (item instanceof Annotation annotation && isMutAnnotation(annotation))
        return true;
      if (item instanceof IExtendedModifier modifier
          && modifier.isAnnotation()
          && modifier instanceof Annotation annotation
          && isMutAnnotation(annotation))
        return true;
      if (item instanceof SyntheticDimension dimension && dimension.mutable())
        return true;
    }

    return false;
  }

  private static boolean hasMutAnnotation(org.eclipse.jdt.core.dom.IAnnotationBinding[] annotations) {
    for (var annotation : annotations) {
      var annotationType = annotation.getAnnotationType();
      if (annotationType == null)
        continue;

      String name = annotationType.getQualifiedName();
      if (name.equals("org.alveolo.scope.Mut") || name.equals("Mut"))
        return true;
    }

    return false;
  }

  private static boolean effectivelyFinal(IVariableBinding binding) {
    return binding == null || binding.isEffectivelyFinal();
  }

  private static boolean isMutAnnotation(Annotation annotation) {
    var typeName = annotation.getTypeName().getFullyQualifiedName();
    return typeName.equals("Mut") || typeName.equals("org.alveolo.scope.Mut");
  }

  private static boolean suppressesMutationChecker(List<?> modifiers) {
    for (Object item : modifiers) {
      if (!(item instanceof Annotation annotation))
        continue;

      if (!annotation.getTypeName().getFullyQualifiedName().equals("SuppressWarnings")
          && !annotation.getTypeName().getFullyQualifiedName().equals("java.lang.SuppressWarnings"))
        continue;

      if (annotation instanceof SingleMemberAnnotation singleMember)
        return suppressionExpressionMatches(singleMember.getValue());

      if (annotation instanceof NormalAnnotation normal) {
        for (Object value : normal.values()) {
          if (value.toString().contains(CHECKER_SUPPRESSION)
              || value.toString().contains("all"))
            return true;
        }
      }

      if (annotation instanceof MarkerAnnotation)
        return false;
    }

    return false;
  }

  private static boolean suppressionExpressionMatches(Expression expression) {
    if (expression instanceof StringLiteral literal)
      return suppressionValueMatches(literal.getLiteralValue());

    if (expression instanceof org.eclipse.jdt.core.dom.ArrayInitializer initializer) {
      for (Object item : initializer.expressions()) {
        if (item instanceof Expression itemExpression
            && suppressionExpressionMatches(itemExpression))
          return true;
      }
    }

    return false;
  }

  private static boolean suppressionValueMatches(String value) {
    return CHECKER_SUPPRESSION.equals(value)
        || "org.alveolo.scope.MutationChecker".equals(value)
        || "all".equals(value);
  }

  private static String key(IBinding binding) {
    return binding == null ? null : binding.getKey();
  }

  private static String fieldKey(IVariableBinding binding, String fallback) {
    String key = key(binding == null ? null : binding.getVariableDeclaration());
    return key == null ? fallback : key;
  }

  private record SyntheticDimension(boolean mutable) {}
}
