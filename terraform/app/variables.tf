variable "aws_region" {
  description = "Região AWS onde a infraestrutura compartilhada está provisionada."
  type        = string
  default     = "us-east-1"
}

variable "project_name" {
  description = "Nome do projeto."
  type        = string
  default     = "mekano"
}

variable "service_name" {
  description = "Nome do microserviço."
  type        = string
  default     = "mekano-billing-service"
}

variable "environment" {
  description = "Ambiente de implantação (dev, hml, prod)."
  type        = string
  default     = "prod"

  validation {
    condition     = contains(["dev", "hml", "prod"], var.environment)
    error_message = "environment deve ser dev, hml ou prod."
  }
}

# -----------------------------------------------------------------------------
# Infraestrutura Compartilhada (EKS OIDC para IRSA)
# -----------------------------------------------------------------------------
variable "eks_cluster_name" {
  description = "Nome do cluster EKS compartilhado."
  type        = string
}

variable "k8s_namespace" {
  description = "Namespace Kubernetes do ServiceAccount (usado na trust policy do IRSA)."
  type        = string
  default     = "mekano"
}

# -----------------------------------------------------------------------------
# Mensageria (SQS FIFO próprio + integração SNS/SQS com o OS Service)
# -----------------------------------------------------------------------------
variable "sqs_inbound_queue_name" {
  description = "Nome base da fila SQS FIFO de entrada do Billing (eventos da OS)."
  type        = string
  default     = "billing-os-events"
}

variable "sqs_max_receive_count" {
  description = "Tentativas antes de enviar mensagem para a DLQ."
  type        = number
  default     = 5
}

variable "os_events_sns_topic_name" {
  description = "Nome base do tópico SNS FIFO publicado pelo serviço de OS."
  type        = string
  default     = "os-events"
}

variable "os_inbound_sqs_queue_name" {
  description = "Nome base da fila SQS FIFO de entrada do serviço de OS."
  type        = string
  default     = "os-inbound"
}

variable "sns_filter_event_types" {
  description = "Tipos de evento filtrados na assinatura do tópico SNS os-events.fifo."
  type        = list(string)
  default     = ["DiagnosticoFinalizado", "OSFinalizada", "OSCancelada", "RefazerOrcamentoSolicitado"]
}
