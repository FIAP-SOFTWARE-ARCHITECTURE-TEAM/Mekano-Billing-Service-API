output "sqs_inbound_queue_url" {
  description = "URL da fila SQS FIFO billing-os-events."
  value       = aws_sqs_queue.billing_os_events.url
}

output "sqs_inbound_queue_arn" {
  description = "ARN da fila SQS FIFO billing-os-events."
  value       = aws_sqs_queue.billing_os_events.arn
}

output "sqs_inbound_dlq_arn" {
  description = "ARN da DLQ SQS FIFO billing-os-events-dlq."
  value       = aws_sqs_queue.billing_os_events_dlq.arn
}

output "os_inbound_queue_url" {
  description = "URL da fila SQS FIFO os-inbound do serviço de OS (destino dos eventos do Billing)."
  value       = data.aws_sqs_queue.os_inbound.url
}

output "irsa_role_arn" {
  description = "ARN da IAM Role (IRSA) vinculada ao ServiceAccount no EKS."
  value       = aws_iam_role.billing_service.arn
}

output "sqs_inbound_dlq_url" {
  description = "URL da DLQ SQS FIFO billing-os-events-dlq (BILLING_OS_EVENTS_DLQ_URL: destino das mensagens inválidas)."
  value       = aws_sqs_queue.billing_os_events_dlq.url
}
