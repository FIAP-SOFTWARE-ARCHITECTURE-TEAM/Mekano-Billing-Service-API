output "rds_endpoint" {
  description = "Endpoint do RDS PostgreSQL exclusivo do serviço de Billing."
  value       = aws_db_instance.billing.address
}

output "rds_port" {
  description = "Porta do RDS PostgreSQL."
  value       = aws_db_instance.billing.port
}

output "db_secret_name" {
  description = "Nome do Secret no Secrets Manager consumido pelo stack da aplicação."
  value       = aws_secretsmanager_secret.db.name
}

output "db_secret_arn" {
  description = "ARN do Secret no Secrets Manager com as credenciais do banco."
  value       = aws_secretsmanager_secret.db.arn
}
