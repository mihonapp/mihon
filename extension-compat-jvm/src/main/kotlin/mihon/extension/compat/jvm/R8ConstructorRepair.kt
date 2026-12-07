package mihon.extension.compat.jvm

import com.googlecode.d2j.DexConstants
import com.googlecode.d2j.Method
import com.googlecode.d2j.node.DexClassNode
import com.googlecode.d2j.node.DexCodeNode
import com.googlecode.d2j.node.DexFileNode
import com.googlecode.d2j.node.DexMethodNode
import com.googlecode.d2j.node.insn.MethodStmtNode
import com.googlecode.d2j.node.insn.Stmt0RNode
import com.googlecode.d2j.node.insn.Stmt2RNode
import com.googlecode.d2j.node.insn.TypeStmtNode
import com.googlecode.d2j.reader.BaseDexFileReader
import com.googlecode.d2j.reader.Op
import com.googlecode.d2j.visitors.DexFileVisitor

/**
 * Repairs R8 constructor elision in DEX before dex2jar translates it.
 *
 * Modern R8 removes trivial delegating `<init>` constructors across one or more inheritance levels
 * (including abstract intermediates) and emits `new-instance v0, LSub;` followed directly by
 * `invoke-direct {v0, ...}, LAncestor;-><init>(...)V`. dex2jar infers the JVM `new` type from the
 * `<init>` owner and turns `new Sub` into `new Ancestor` (e.g. `new java.lang.Object` or
 * `new java.lang.Enum`), causing `ArrayStoreException`, `InstantiationError`, or VM crashes.
 */
private const val PAGE_DESC = "Leu/kanade/tachiyomi/source/model/Page;"
private const val ANDROID_URI_DESC = "Landroid/net/Uri;"
private const val PLATFORM_URI_DESC = "Leu/kanade/tachiyomi/source/model/PlatformUri;"

internal object R8ConstructorRepair {

    private data class CtorSpec(
        val owner: String,
        val superClass: String,
        val paramTypes: List<String>,
    )

    fun wrap(delegate: BaseDexFileReader): BaseDexFileReader {
        val dexFileNode = DexFileNode()
        delegate.accept(dexFileNode)
        repair(dexFileNode)

        return object : BaseDexFileReader {
            override fun getDexVersion(): Int = delegate.dexVersion

            override fun getClassNames(): List<String> = delegate.classNames

            override fun accept(dfv: DexFileVisitor) {
                dexFileNode.accept(dfv)
            }

            override fun accept(dfv: DexFileVisitor, config: Int) {
                dexFileNode.accept(dfv)
            }

            override fun accept(dfv: DexFileVisitor, dexIdx: Int, config: Int) {
                dexFileNode.accept(dfv)
            }
        }
    }

    private fun repair(dexFileNode: DexFileNode) {
        val allNonInterfaceClasses = dexFileNode.clzs
            .filter { clz ->
                clz.superClass != null &&
                    (clz.access and DexConstants.ACC_INTERFACE) == 0
            }
            .associateBy { it.className }

        if (allNonInterfaceClasses.isEmpty()) return

        val ctorsToSynthesize = linkedSetOf<CtorSpec>()

        for (clz in dexFileNode.clzs) {
            val methods = clz.methods ?: continue
            for (methodNode in methods) {
                val stmts = methodNode.codeNode?.stmts ?: continue
                val regTypes = mutableMapOf<Int, String>()

                for (i in stmts.indices) {
                    val stmt = stmts[i]
                    if (stmt is MethodStmtNode && stmt.method.owner == PAGE_DESC) {
                        val hasAndroidUriParam = stmt.method.parameterTypes.any { it == ANDROID_URI_DESC }
                        val hasAndroidUriReturn = stmt.method.returnType == ANDROID_URI_DESC
                        if (hasAndroidUriParam || hasAndroidUriReturn) {
                            val rewrittenParams = stmt.method.parameterTypes
                                .map { if (it == ANDROID_URI_DESC) PLATFORM_URI_DESC else it }
                                .toTypedArray()
                            val rewrittenReturn = if (hasAndroidUriReturn) PLATFORM_URI_DESC else stmt.method.returnType
                            stmts[i] = MethodStmtNode(
                                stmt.op,
                                stmt.args,
                                Method(PAGE_DESC, stmt.method.name, rewrittenParams, rewrittenReturn),
                            )
                            continue
                        }
                    }
                    when {
                        stmt is TypeStmtNode && stmt.op == Op.NEW_INSTANCE -> {
                            regTypes[stmt.a] = stmt.type
                        }

                        stmt is Stmt2RNode && (
                            stmt.op == Op.MOVE_OBJECT ||
                                stmt.op == Op.MOVE_OBJECT_FROM16 ||
                                stmt.op == Op.MOVE_OBJECT_16
                            ) -> {
                            val srcType = regTypes[stmt.b]
                            if (srcType != null) {
                                regTypes[stmt.a] = srcType
                            } else {
                                regTypes.remove(stmt.a)
                            }
                        }

                        stmt is MethodStmtNode &&
                            (stmt.op == Op.INVOKE_DIRECT || stmt.op == Op.INVOKE_DIRECT_RANGE) &&
                            stmt.method.name == "<init>" &&
                            stmt.args.isNotEmpty() -> {
                            val receiverReg = stmt.args[0]
                            val targetType = regTypes[receiverReg] ?: continue
                            if (stmt.method.owner == targetType) {
                                regTypes.remove(receiverReg)
                                continue
                            }
                            val isSuperCallInOwnCtor = methodNode.method.name == "<init>" &&
                                clz.className == targetType
                            if (isSuperCallInOwnCtor) continue

                            val chain = findSuperChain(
                                startType = targetType,
                                ancestorType = stmt.method.owner,
                                classes = allNonInterfaceClasses,
                            ) ?: continue

                            val paramTypes = stmt.method.parameterTypes
                            stmts[i] = MethodStmtNode(
                                stmt.op,
                                stmt.args,
                                Method(targetType, "<init>", paramTypes, "V"),
                            )
                            val paramList = paramTypes.toList()
                            for (node in chain) {
                                ctorsToSynthesize += CtorSpec(
                                    owner = node.className,
                                    superClass = node.superClass!!,
                                    paramTypes = paramList,
                                )
                            }
                            regTypes.remove(receiverReg)
                        }
                    }
                }
            }
        }

        for (spec in ctorsToSynthesize) {
            val clz = allNonInterfaceClasses[spec.owner] ?: continue
            ensureDelegatingConstructor(clz, spec)
        }
    }

    /**
     * Returns the list of DEX classes `[startType, ..., directChildOfAncestor]` if [ancestorType]
     * is reachable along the `superClass` chain of [startType], or `null` otherwise.
     */
    private fun findSuperChain(
        startType: String,
        ancestorType: String,
        classes: Map<String, DexClassNode>,
    ): List<DexClassNode>? {
        val chain = mutableListOf<DexClassNode>()
        var current: String? = startType
        val visited = mutableSetOf<String>()
        while (current != null && visited.add(current)) {
            val node = classes[current] ?: return null
            chain += node
            if (node.superClass == ancestorType) {
                return chain
            }
            current = node.superClass
        }
        return null
    }

    private fun ensureDelegatingConstructor(clz: DexClassNode, spec: CtorSpec) {
        val methods = clz.methods ?: mutableListOf<DexMethodNode>().also { clz.methods = it }
        val paramArray = spec.paramTypes.toTypedArray()
        val alreadyExists = methods.any {
            it.method.name == "<init>" && it.method.parameterTypes.contentEquals(paramArray)
        }
        if (alreadyExists) return

        // Parameter registers in DEX start at 0 (`this`), followed by each parameter (wide types J/D take 2 regs).
        val argRegs = mutableListOf(0)
        var nextReg = 1
        for (paramType in spec.paramTypes) {
            argRegs += nextReg
            nextReg += if (paramType == "J" || paramType == "D") 2 else 1
        }

        val ctorMethod = Method(clz.className, "<init>", paramArray, "V")
        val ctorNode = DexMethodNode(
            DexConstants.ACC_PUBLIC or DexConstants.ACC_CONSTRUCTOR,
            ctorMethod,
        )
        val invokeOp = if (argRegs.size > 5) Op.INVOKE_DIRECT_RANGE else Op.INVOKE_DIRECT
        val codeNode = DexCodeNode().apply {
            totalRegister = nextReg
            stmts.add(
                MethodStmtNode(
                    invokeOp,
                    argRegs.toIntArray(),
                    Method(spec.superClass, "<init>", paramArray, "V"),
                ),
            )
            stmts.add(Stmt0RNode(Op.RETURN_VOID))
        }
        ctorNode.codeNode = codeNode
        methods.add(ctorNode)
    }
}
