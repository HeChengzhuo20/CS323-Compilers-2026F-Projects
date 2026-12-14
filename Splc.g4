parser grammar Splc;
options { tokenVocab=SplLexer; }

program: globalDef* EOF;
globalDef: globalVarDef | structDef | functionDef ;

globalVarDef: variableDecl SEMI;

structDef: STRUCT Identifier LBRACE fieldDef* RBRACE SEMI;
fieldDef: variableDecl SEMI;

functionDef: type Identifier LPAREN parameterList? RPAREN block;
parameterList: parameter (COMMA parameter)*;
parameter: variableDecl;

type: INT | STRUCT Identifier;
variableDecl: type Identifier arrayDimension*;
arrayDimension: LBRACK Number RBRACK;

block: LBRACE statement* RBRACE;
statement
 : block                # BlockStmt
 | localVarDef          # LocalVarStmt
 | ifStatement          # IfStmt
 | whileStatement       # WhileStmt
 | returnStatement      # ReturnStmt
 | expressionStatement  # ExprStmt
 ;

localVarDef: variableDecl (ASSIGN expression)? SEMI;
ifStatement: IF LPAREN expression RPAREN block (ELSE block)?;
whileStatement: WHILE LPAREN expression RPAREN block;
returnStatement: RETURN expression SEMI;
expressionStatement: expression SEMI;

argumentList: expression (COMMA expression)*;
expression
 : Number                                         # NumberExpr
 | Identifier LPAREN argumentList? RPAREN         # CallExpr
 | Identifier                                     # VariableExpr
 | LPAREN expression RPAREN                       # ParenExpr
 | expression LBRACK expression RBRACK            # IndexExpr
 | expression op=DOT Identifier                   # MemberExpr
 | <assoc=right> expression op=POW expression     # PowExpr
 | op=(PLUS | MINUS | NOT) expression             # UnaryExpr
 | expression (MUL | DIV | MOD) expression        # MulDivModExpr
 | expression op=(PLUS | MINUS) expression        # AddSubExpr
 | expression op=(LT | LE | GT | GE) expression   # RelationExpr
 | expression op=(EQ | NEQ) expression            # EqNeqExpr
 | expression op=AND expression                   # AndExpr
 | expression op=OR expression                    # OrExpr
 | <assoc=right> expression op=ASSIGN expression  # AssignExpr
 ;
