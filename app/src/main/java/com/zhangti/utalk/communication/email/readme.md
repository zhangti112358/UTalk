# 邮件

- Email.kt 定义发件账号、服务商、地址校验、纯文本邮件与 EmailSender 接口。
- EmailAccounts.kt 负责测试、保存、默认账号和移除，凭据只交给收发实现。
- SmtpEmailSender.kt 通过隐式 TLS 连接 QQ SMTP，检查服务器身份，提交 UTF-8 MIME 邮件。提交异常不重试。

新增服务商时先定义支持的域名和认证方式。其他协议可实现 EmailSender 并按账号分发。

ImapInbox.kt 通过 IMAPS 只读查询收件箱和归档，使用文件夹、UIDVALIDITY 与 UID 取正文，跳过附件。日期按手机时区计算。
